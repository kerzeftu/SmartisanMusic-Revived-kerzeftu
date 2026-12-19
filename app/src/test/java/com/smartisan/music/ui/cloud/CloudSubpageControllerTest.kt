package com.smartisan.music.ui.cloud

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSubpageControllerTest {
    private class FakeSubpageSource : CloudSubpageUiSource {
        var discover: CloudLoadResult<CloudDiscoverSnapshot> = CloudLoadResult.Unavailable
        var chartsArtists: CloudLoadResult<CloudChartsArtistsSnapshot> = CloudLoadResult.Unavailable
        var artist: CloudLoadResult<CloudArtistDetail> = CloudLoadResult.Unavailable
        var playlistSquare: CloudLoadResult<CloudPlaylistSquareSnapshot> = CloudLoadResult.Unavailable
        var comments: CloudLoadResult<CloudCommentsPage> = CloudLoadResult.Unavailable

        var lastDiscoverForce: Boolean? = null
        var lastArtistId: String? = null
        var lastSquareCategory: String? = null
        var lastSquareForce: Boolean? = null
        val commentCalls = mutableListOf<Triple<String, CloudCommentSort, String?>>()

        override suspend fun loadDiscover(forceRefresh: Boolean): CloudLoadResult<CloudDiscoverSnapshot> {
            lastDiscoverForce = forceRefresh
            return discover
        }

        override suspend fun loadChartsArtists(forceRefresh: Boolean): CloudLoadResult<CloudChartsArtistsSnapshot> =
            chartsArtists

        override suspend fun loadArtist(artistId: String): CloudLoadResult<CloudArtistDetail> {
            lastArtistId = artistId
            return artist
        }

        override suspend fun loadPlaylistSquare(
            category: String,
            forceRefresh: Boolean,
        ): CloudLoadResult<CloudPlaylistSquareSnapshot> {
            lastSquareCategory = category
            lastSquareForce = forceRefresh
            return playlistSquare
        }

        override suspend fun loadComments(
            songId: String,
            sort: CloudCommentSort,
            cursor: String?,
        ): CloudLoadResult<CloudCommentsPage> {
            commentCalls += Triple(songId, sort, cursor)
            return comments
        }
    }

    private fun discoverSnapshot() =
        CloudDiscoverSnapshot(
            banners = listOf(CloudBanner(id = "b1", title = "焦点", target = CloudBannerTarget.Playlist, targetId = "9")),
            toplists = listOf(CloudToplist(id = "19723756", title = "飙升榜")),
        )

    @Test
    fun loadedDiscoverStaysVisibleWhenRefreshFails() =
        runBlocking {
            val source = FakeSubpageSource()
            source.discover = CloudLoadResult.Success(discoverSnapshot())
            val controller = CloudSubpageController(source)

            controller.loadDiscover()
            assertEquals(CloudResourcePhase.Success, controller.discover.value.phase)
            assertNotNull(controller.discover.value.data)
            assertEquals(false, source.lastDiscoverForce)

            source.discover = CloudLoadResult.Failure("网络异常")
            controller.loadDiscover(forceRefresh = true)

            val state = controller.discover.value
            assertEquals(CloudResourcePhase.Success, state.phase)
            assertEquals(discoverSnapshot(), state.data)
            assertEquals("网络异常", state.message)
            assertFalse(state.refreshing)
            assertEquals(true, source.lastDiscoverForce)
        }

    @Test
    fun unavailableAndFailureNeverBecomeEmptySuccessfulData() =
        runBlocking {
            val source = FakeSubpageSource()
            val controller = CloudSubpageController(source)

            controller.loadDiscover()
            assertEquals(CloudResourcePhase.Unavailable, controller.discover.value.phase)
            assertNull(controller.discover.value.data)

            source.discover = CloudLoadResult.Failure("服务错误")
            controller.loadDiscover()
            assertEquals(CloudResourcePhase.Error, controller.discover.value.phase)
            assertEquals("服务错误", controller.discover.value.message)
            assertNull(controller.discover.value.data)
        }

    @Test
    fun staleResultCarriesDataAndMessage() =
        runBlocking {
            val source = FakeSubpageSource()
            source.chartsArtists =
                CloudLoadResult.Stale(
                    CloudChartsArtistsSnapshot(
                        artists = listOf(CloudArtistSummary(id = "6452", name = "歌手")),
                    ),
                    "离线缓存",
                )
            val controller = CloudSubpageController(source)

            controller.loadChartsArtists()

            val state = controller.chartsArtists.value
            assertEquals(CloudResourcePhase.Success, state.phase)
            assertEquals("离线缓存", state.message)
            assertEquals(listOf("6452"), state.data?.artists?.map { it.id })
        }

    @Test
    fun artistChangeResetsPreviousArtistData() =
        runBlocking {
            val source = FakeSubpageSource()
            source.artist = CloudLoadResult.Success(CloudArtistDetail(id = "1", name = "甲"))
            val controller = CloudSubpageController(source)

            controller.loadArtist("1")
            assertEquals("甲", controller.artist.value.data?.name)

            source.artist = CloudLoadResult.Failure("加载失败")
            controller.loadArtist("2")

            assertEquals("2", source.lastArtistId)
            assertEquals(CloudResourcePhase.Error, controller.artist.value.phase)
            assertNull(controller.artist.value.data)
        }

    @Test
    fun playlistSquarePassesCategoryAndResetsOnSwitch() =
        runBlocking {
            val source = FakeSubpageSource()
            source.playlistSquare =
                CloudLoadResult.Success(
                    CloudPlaylistSquareSnapshot(
                        category = "推荐",
                        playlists = listOf(CloudCollection(CloudCollectionKind.Playlist, "1", "歌单")),
                    ),
                )
            val controller = CloudSubpageController(source)

            controller.loadPlaylistSquare("推荐")
            assertEquals("推荐", source.lastSquareCategory)
            assertEquals(1, controller.playlistSquare.value.data?.playlists?.size)

            source.playlistSquare = CloudLoadResult.Failure("分类加载失败")
            controller.loadPlaylistSquare("摇滚", forceRefresh = true)

            assertEquals("摇滚", source.lastSquareCategory)
            assertEquals(true, source.lastSquareForce)
            assertEquals(CloudResourcePhase.Error, controller.playlistSquare.value.phase)
            assertNull(controller.playlistSquare.value.data)
        }

    @Test
    fun commentsDeduplicateHotCommentsAndPaginateWithCursor() =
        runBlocking {
            val source = FakeSubpageSource()
            val hot = CloudComment(id = "h1", nickname = "甲", content = "热评")
            val normal = CloudComment(id = "c1", nickname = "乙", content = "普通")
            source.comments =
                CloudLoadResult.Success(
                    CloudCommentsPage(
                        totalCount = 3,
                        hotComments = listOf(hot),
                        comments = listOf(hot, normal),
                        hasMore = true,
                        cursor = "cursor-2",
                    ),
                )
            val controller = CloudSubpageController(source)

            controller.loadComments("100", CloudCommentSort.Recommend)

            val first = controller.comments.value
            assertEquals(CloudResourcePhase.Success, first.phase)
            assertEquals(listOf("h1"), first.hotComments.map { it.id })
            assertEquals(listOf("c1"), first.comments.map { it.id })
            assertEquals(3, first.totalCount)
            assertTrue(first.hasMore)
            assertEquals("cursor-2", first.cursor)
            assertEquals(Triple("100", CloudCommentSort.Recommend, null), source.commentCalls.last())

            source.comments =
                CloudLoadResult.Success(
                    CloudCommentsPage(
                        totalCount = 3,
                        comments = listOf(normal, CloudComment(id = "c2", nickname = "丙", content = "更多")),
                        hasMore = false,
                        cursor = "",
                    ),
                )
            controller.loadMoreComments()

            val second = controller.comments.value
            assertEquals(listOf("c1", "c2"), second.comments.map { it.id })
            assertEquals(Triple("100", CloudCommentSort.Recommend, "cursor-2"), source.commentCalls.last())
            assertFalse(second.hasMore)
            assertFalse(second.loadingMore)

            source.comments =
                CloudLoadResult.Success(
                    CloudCommentsPage(
                        totalCount = 5,
                        hotComments = listOf(hot),
                        comments = listOf(CloudComment(id = "h1", nickname = "甲", content = "热评")),
                        hasMore = false,
                    ),
                )
            controller.loadComments("100", CloudCommentSort.Latest)
            assertEquals(emptyList<String>(), controller.comments.value.hotComments.map { it.id })
            assertEquals(Triple("100", CloudCommentSort.Latest, null), source.commentCalls.last())
        }

    @Test
    fun loadMoreIgnoredWhenNoMorePages() =
        runBlocking {
            val source = FakeSubpageSource()
            source.comments =
                CloudLoadResult.Success(
                    CloudCommentsPage(
                        totalCount = 1,
                        comments = listOf(CloudComment(id = "c1", nickname = "甲", content = "评论")),
                        hasMore = false,
                    ),
                )
            val controller = CloudSubpageController(source)

            controller.loadComments("1", CloudCommentSort.Hot)
            val calls = source.commentCalls.size
            controller.loadMoreComments()

            assertEquals(calls, source.commentCalls.size)
            assertEquals(listOf("c1"), controller.comments.value.comments.map { it.id })
        }
}
