package com.smartisan.music.ui.cloud

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudHomeModelTest {
    private class FakeSource(
        var home: CloudLoadResult<CloudHomeSnapshot> = CloudLoadResult.Unavailable,
        var gate: CompletableDeferred<CloudLoadResult<CloudHomeSnapshot>>? = null,
        var login: CloudLoginUiState = CloudLoginUiState.SignedOut,
    ) : CloudMusicUiSource {
        override val loginState: StateFlow<CloudLoginUiState> = MutableStateFlow(login)

        override suspend fun loadHome(): CloudLoadResult<CloudHomeSnapshot> {
            val pending = gate
            return if (pending != null) pending.await() else home
        }

        override suspend fun search(query: String): CloudLoadResult<CloudSearchResults> =
            CloudLoadResult.Unavailable

        override suspend fun loadCollection(
            kind: CloudCollectionKind,
            id: String,
        ): CloudLoadResult<CloudCollectionDetail> = CloudLoadResult.Unavailable

        override fun requestLogin() = Unit

        override fun cancelLogin() = Unit
    }

    private class MemoryStore(
        var value: CloudHomePreference = CloudHomePreference.Mixed,
    ) : CloudHomePreferenceStore {
        override fun read(): CloudHomePreference = value

        override fun write(preference: CloudHomePreference) {
            value = preference
        }
    }

    private fun filledSnapshot() =
        CloudHomeSnapshot(
            account = CloudAccountState.SignedIn(CloudUserProfile(userId = "9", nickname = "云村用户")),
            recentTracks = listOf(CloudTrack(id = "t-old", title = "旧歌", lastPlayedAtEpochMillis = 1L)),
            recentCollections =
                listOf(
                    CloudCollection(
                        kind = CloudCollectionKind.Playlist,
                        id = "p1",
                        title = "我的歌单",
                        lastOpenedAtEpochMillis = 2L,
                    )
                ),
            dailyRecommendation =
                CloudDailyRecommendation(
                    dateLabel = "12月20日",
                    tracks = listOf(CloudTrack(id = "d1", title = "每日歌曲")),
                ),
            recommendedPlaylists =
                listOf(
                    CloudCollection(
                        kind = CloudCollectionKind.Playlist,
                        id = "r1",
                        title = "推荐歌单",
                    )
                ),
            exploreKeywords = listOf("华语"),
        )

    @Test
    fun homeEntriesAreUniqueOrderedAndGroupedForCompactHome() {
        val entries = cloudHomeEntries()

        assertEquals(5, entries.size)
        assertEquals("entry ids must be unique", entries.size, entries.map { it.id }.toSet().size)
        assertEquals("entry labels must be unique", entries.size, entries.map { it.label }.toSet().size)
        assertTrue(entries.all { it.label.isNotBlank() })
        assertEquals(
            listOf(CloudHomeEntryGroup.Discover),
            entries.map { it.group }.distinct(),
        )
        assertEquals(
            listOf(
                CloudHomeEntryId.MyMusic,
                CloudHomeEntryId.DailyRecommendation,
                CloudHomeEntryId.Fm,
                CloudHomeEntryId.PlaylistSquare,
                CloudHomeEntryId.ChartsArtists,
            ),
            entries.map { it.id },
        )
        assertEquals(
            listOf(
                "我的云音乐",
                "每日歌曲推荐",
                "私人 FM",
                "歌单广场",
                "榜单与歌手",
            ),
            entries.map { it.label },
        )
        assertEquals("入口顺序必须稳定", entries, cloudHomeEntries())
    }

    @Test
    fun homeEntryCountsMatchGroupLabels() {
        val entries = cloudHomeEntries()

        val discover = entries.filter { it.group == CloudHomeEntryGroup.Discover }
        val mine = entries.filter { it.group == CloudHomeEntryGroup.Mine }
        assertEquals(5, discover.size)
        assertEquals(0, mine.size)
        assertEquals(CloudHomeEntryGroup.Discover.label, "快捷入口")
        assertEquals(CloudHomeEntryGroup.Mine.label, "我的")
        assertEquals(entries.take(discover.size), discover)
        assertEquals(entries.drop(discover.size), mine)
        assertEquals(discover, cloudHomeEntriesFor(CloudHomeEntryGroup.Discover))
        assertEquals(mine, cloudHomeEntriesFor(CloudHomeEntryGroup.Mine))
        assertEquals(entries, discover + mine)
        assertTrue(discover.none { it.id in mine.map { other -> other.id } })
    }

    @Test
    fun homeSectionOrderPerPreferenceIsStableAndHasNoDuplicates() {
        val expected =
            mapOf(
                CloudHomePreference.MyContentOnly to
                    listOf(
                        CloudHomeSection.RecentTracks,
                        CloudHomeSection.RecentCollections,
                    ),
                CloudHomePreference.Mixed to
                    listOf(
                        CloudHomeSection.RecentTracks,
                        CloudHomeSection.DailyRecommendation,
                        CloudHomeSection.RecentCollections,
                        CloudHomeSection.Explore,
                    ),
                CloudHomePreference.RecommendedFirst to
                    listOf(
                        CloudHomeSection.DailyRecommendation,
                        CloudHomeSection.RecentTracks,
                        CloudHomeSection.RecentCollections,
                        CloudHomeSection.Explore,
                    ),
            )

        expected.forEach { (preference, sections) ->
            val actual = cloudHomeSections(preference)
            assertEquals("分区顺序不符: $preference", sections, actual)
            assertEquals("分区不得重复: $preference", actual.size, actual.toSet().size)
            assertEquals(actual, cloudHomeSections(preference))
        }
        assertFalse(
            CloudHomeSection.DailyRecommendation in cloudHomeSections(CloudHomePreference.MyContentOnly)
        )
        assertFalse(
            CloudHomeSection.Explore in cloudHomeSections(CloudHomePreference.MyContentOnly)
        )
    }

    @Test
    fun contentModeNeverTreatsUnloadedOrFailedStateAsContent() {
        assertEquals(
            CloudHomeContentMode.Loading,
            cloudHomeContentMode(CloudHomeUiState()),
        )
        assertEquals(
            CloudHomeContentMode.Unavailable,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Unavailable)),
        )
        assertEquals(
            CloudHomeContentMode.Error,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Error)),
        )
        assertEquals(
            CloudHomeContentMode.Empty,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Offline)),
        )
        assertEquals(
            CloudHomeContentMode.Empty,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Ready)),
        )
        assertEquals(
            CloudHomeContentMode.Content,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Ready, snapshot = filledSnapshot())),
        )
        assertEquals(
            CloudHomeContentMode.Content,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Offline, snapshot = filledSnapshot())),
        )
        assertEquals(
            CloudHomeContentMode.Content,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Error, snapshot = filledSnapshot())),
        )
        assertEquals(
            CloudHomeContentMode.Content,
            cloudHomeContentMode(CloudHomeUiState(phase = CloudHomePhase.Unavailable, snapshot = filledSnapshot())),
        )
    }

    @Test
    fun loadingStateIsShownUntilSourceResponds() =
        runBlocking {
            val gate = CompletableDeferred<CloudLoadResult<CloudHomeSnapshot>>()
            val source = FakeSource(gate = gate)
            val controller = CloudMusicController(source, MemoryStore())

            assertEquals(CloudHomeContentMode.Loading, cloudHomeContentMode(controller.homeState.value))
            assertNull(controller.homeState.value.snapshot)

            val job = launch { controller.refreshHome() }
            yield()

            val loading = controller.homeState.value
            assertEquals(CloudHomePhase.Loading, loading.phase)
            assertTrue(loading.refreshing)
            assertNull(loading.snapshot)
            assertEquals(CloudHomeContentMode.Loading, cloudHomeContentMode(loading))

            gate.complete(CloudLoadResult.Success(filledSnapshot()))
            job.join()

            val ready = controller.homeState.value
            assertEquals(CloudHomePhase.Ready, ready.phase)
            assertFalse(ready.refreshing)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(ready))
            assertEquals(filledSnapshot(), ready.snapshot)
        }

    @Test
    fun emptySuccessRemainsAnEmptyLibraryWithoutFabricatedContent() =
        runBlocking {
            val source = FakeSource(home = CloudLoadResult.Success(CloudHomeSnapshot()))
            val controller = CloudMusicController(source, MemoryStore())

            controller.refreshHome()

            val state = controller.homeState.value
            assertEquals(CloudHomePhase.Ready, state.phase)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(state))
            assertFalse(state.refreshing)
            assertNull(state.notice)
            val snapshot = state.snapshot
            assertEquals(CloudHomeSnapshot(), snapshot)
            assertEquals(CloudAccountState.SignedOut, snapshot?.account)
            assertNull(snapshot?.dailyRecommendation)
            assertTrue(snapshot?.recentTracks.orEmpty().isEmpty())
            assertTrue(snapshot?.recentCollections.orEmpty().isEmpty())
            assertTrue(snapshot?.recommendedPlaylists.orEmpty().isEmpty())
            assertTrue(snapshot?.exploreKeywords.orEmpty().isEmpty())
        }

    @Test
    fun failureAndUnavailableWithoutSnapshotNeverBecomeContentOrEmptyLibrary() =
        runBlocking {
            val source = FakeSource(home = CloudLoadResult.Failure("网络异常"))
            val controller = CloudMusicController(source, MemoryStore())

            controller.refreshHome()

            val error = controller.homeState.value
            assertEquals(CloudHomePhase.Error, error.phase)
            assertNull(error.snapshot)
            assertEquals(CloudHomeContentMode.Error, cloudHomeContentMode(error))
            assertEquals("网络异常", error.notice?.message)
            assertEquals(true, error.notice?.canRetry)
            assertFalse(error.refreshing)

            source.home = CloudLoadResult.Unavailable
            controller.refreshHome()

            val unavailable = controller.homeState.value
            assertEquals(CloudHomePhase.Unavailable, unavailable.phase)
            assertNull(unavailable.snapshot)
            assertEquals(CloudHomeContentMode.Unavailable, cloudHomeContentMode(unavailable))
            assertEquals("网易云音乐暂不可用", unavailable.notice?.message)
            assertEquals(true, unavailable.notice?.canRetry)
            assertFalse(unavailable.refreshing)
        }

    @Test
    fun refreshKeepsPreviousSnapshotAndShowsNoticeOnFailure() =
        runBlocking {
            val source = FakeSource(home = CloudLoadResult.Success(filledSnapshot()))
            val controller = CloudMusicController(source, MemoryStore())
            controller.refreshHome()
            assertEquals(filledSnapshot(), controller.homeState.value.snapshot)

            source.home = CloudLoadResult.Failure("连接超时")
            controller.refreshHome()

            val failed = controller.homeState.value
            assertEquals(CloudHomePhase.Error, failed.phase)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(failed))
            assertEquals(filledSnapshot(), failed.snapshot)
            assertEquals("连接超时", failed.notice?.message)
            assertFalse(failed.refreshing)

            source.home = CloudLoadResult.Success(CloudHomeSnapshot())
            controller.refreshHome()

            val refreshed = controller.homeState.value
            assertEquals(CloudHomePhase.Ready, refreshed.phase)
            assertNull(refreshed.notice)
            assertEquals(CloudHomeSnapshot(), refreshed.snapshot)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(refreshed))
        }

    @Test
    fun inFlightRefreshDoesNotHideLoadedContent() =
        runBlocking {
            val source = FakeSource(home = CloudLoadResult.Success(filledSnapshot()))
            val controller = CloudMusicController(source, MemoryStore())
            controller.refreshHome()

            val gate = CompletableDeferred<CloudLoadResult<CloudHomeSnapshot>>()
            source.gate = gate
            val job = launch { controller.refreshHome() }
            yield()

            val refreshing = controller.homeState.value
            assertEquals(CloudHomePhase.Ready, refreshing.phase)
            assertTrue(refreshing.refreshing)
            assertEquals(filledSnapshot(), refreshing.snapshot)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(refreshing))

            gate.complete(CloudLoadResult.Failure("刷新失败"))
            job.join()

            val failed = controller.homeState.value
            assertEquals(CloudHomePhase.Error, failed.phase)
            assertFalse(failed.refreshing)
            assertEquals(filledSnapshot(), failed.snapshot)
            assertEquals("刷新失败", failed.notice?.message)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(failed))
        }

    @Test
    fun staleResultIsOfflineContentWithNoticeAndSignedOutProfileIsNotInvented() =
        runBlocking {
            val source =
                FakeSource(
                    home = CloudLoadResult.Stale(CloudHomeSnapshot(), "离线缓存"),
                    login = CloudLoginUiState.SignedOut,
                )
            val controller = CloudMusicController(source, MemoryStore())

            controller.refreshHome()

            val state = controller.homeState.value
            assertEquals(CloudHomePhase.Offline, state.phase)
            assertEquals(CloudHomeContentMode.Content, cloudHomeContentMode(state))
            assertEquals("离线缓存", state.notice?.message)
            assertEquals(CloudHomeSnapshot(), state.snapshot)
            assertEquals(CloudLoginUiState.SignedOut, controller.loginState.value)
        }
}
