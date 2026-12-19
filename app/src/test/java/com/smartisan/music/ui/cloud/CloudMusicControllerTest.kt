package com.smartisan.music.ui.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudMusicControllerTest {
    private class FakeSource(
        var home: CloudLoadResult<CloudHomeSnapshot> = CloudLoadResult.Unavailable,
        var searchResult: CloudLoadResult<CloudSearchResults> = CloudLoadResult.Unavailable,
        var collection: CloudLoadResult<CloudCollectionDetail> = CloudLoadResult.Unavailable,
    ) : CloudMusicUiSource {
        override val loginState: StateFlow<CloudLoginUiState> =
            MutableStateFlow(CloudLoginUiState.SignedOut)

        var lastSearchQuery: String? = null

        override suspend fun loadHome(): CloudLoadResult<CloudHomeSnapshot> = home

        override suspend fun search(query: String): CloudLoadResult<CloudSearchResults> {
            lastSearchQuery = query
            return searchResult
        }

        override suspend fun loadCollection(
            kind: CloudCollectionKind,
            id: String,
        ): CloudLoadResult<CloudCollectionDetail> = collection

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

    @Test
    fun homeSortsRecentContentAndKeepsStaleDataAsOffline() =
        runBlocking {
            val snapshot =
                CloudHomeSnapshot(
                    recentTracks =
                        listOf(
                            CloudTrack(id = "old", title = "Old", lastPlayedAtEpochMillis = 1L),
                            CloudTrack(id = "new", title = "New", lastPlayedAtEpochMillis = 5L),
                        ),
                    recentCollections =
                        listOf(
                            CloudCollection(
                                kind = CloudCollectionKind.Playlist,
                                id = "playlist",
                                title = "Playlist",
                                lastOpenedAtEpochMillis = 2L,
                            ),
                            CloudCollection(
                                kind = CloudCollectionKind.Album,
                                id = "album",
                                title = "Album",
                                lastOpenedAtEpochMillis = 9L,
                            ),
                        ),
                )
            val controller =
                CloudMusicController(
                    FakeSource(home = CloudLoadResult.Stale(snapshot, "离线缓存")),
                    MemoryStore(),
                )

            controller.refreshHome()

            val state = controller.homeState.value
            assertEquals(CloudHomePhase.Offline, state.phase)
            assertEquals(listOf("new", "old"), state.snapshot!!.recentTracks.map { it.id })
            assertEquals(listOf("album", "playlist"), state.snapshot!!.recentCollections.map { it.id })
            assertEquals("离线缓存", state.notice?.message)
        }

    @Test
    fun unavailableSourceNeverBecomesAnEmptyLibrary() =
        runBlocking {
            val controller = CloudMusicController(UnavailableCloudMusicUiSource, MemoryStore())

            controller.refreshHome()

            assertEquals(CloudHomePhase.Unavailable, controller.homeState.value.phase)
            assertNull(controller.homeState.value.snapshot)
            assertTrue(controller.homeState.value.notice != null)
        }

    @Test
    fun searchTrimsQueryAndReturnsToIdleForBlankInput() =
        runBlocking {
            val results =
                CloudSearchResults(tracks = listOf(CloudTrack(id = "t1", title = "Song")))
            val source = FakeSource(searchResult = CloudLoadResult.Success(results))
            val controller = CloudMusicController(source, MemoryStore())

            controller.search("  周杰伦  ")
            assertEquals("周杰伦", source.lastSearchQuery)
            assertEquals(CloudSearchPhase.Success, controller.searchState.value.phase)
            assertEquals("周杰伦", controller.searchState.value.query)
            assertEquals(results, controller.searchState.value.results)

            controller.search("   ")
            assertEquals(CloudSearchPhase.Idle, controller.searchState.value.phase)
            assertEquals("周杰伦", source.lastSearchQuery)
        }

    @Test
    fun searchFailureAndCollectionRequestsAreNotFabricated() =
        runBlocking {
            val source = FakeSource(searchResult = CloudLoadResult.Failure("网络异常"))
            val controller = CloudMusicController(source, MemoryStore())

            controller.search("晴天")
            assertEquals(CloudSearchPhase.Error, controller.searchState.value.phase)
            assertEquals("网络异常", controller.searchState.value.message)
            assertNull(controller.searchState.value.results)

            controller.loadCollection(
                CloudCollectionRequest(CloudCollectionKind.Album, "42", "测试专辑")
            )
            assertEquals(CloudCollectionPhase.Unavailable, controller.collectionState.value.phase)
            assertEquals("42", controller.collectionState.value.request?.id)
            assertNull(controller.collectionState.value.detail)
        }

    @Test
    fun homePreferenceIsPersistedThroughTheStore() {
        val store = MemoryStore()
        val controller = CloudMusicController(UnavailableCloudMusicUiSource, store)

        controller.setHomePreference(CloudHomePreference.RecommendedFirst)

        assertEquals(CloudHomePreference.RecommendedFirst, controller.preference.value)
        assertEquals(CloudHomePreference.RecommendedFirst, store.read())
        assertEquals(
            listOf(
                CloudHomeSection.DailyRecommendation,
                CloudHomeSection.RecentTracks,
                CloudHomeSection.RecentCollections,
                CloudHomeSection.Explore,
            ),
            cloudHomeSections(CloudHomePreference.RecommendedFirst),
        )
    }
}
