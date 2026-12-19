package com.smartisan.music.ui.playback

import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage
import com.smartisan.music.ui.components.cloud.CloudCommentGateway
import com.smartisan.music.ui.components.cloud.CloudCommentLikeOutcome
import com.smartisan.music.ui.components.cloud.CloudCommentMessages
import com.smartisan.music.ui.components.cloud.CloudCommentSort
import com.smartisan.music.ui.components.cloud.CloudCommentsPhase
import com.smartisan.music.ui.components.cloud.CloudCommentsUiState
import com.smartisan.music.ui.components.cloud.PlaybackCloudCommentController
import com.smartisan.music.ui.components.cloud.withFirstPage
import com.smartisan.music.ui.components.cloud.withNextPage
import com.smartisan.music.ui.components.cloud.withSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCloudInteractionsTest {
    // ---------------------------------------------------------------------------------------
    // Cloud artwork URL / decoding
    // ---------------------------------------------------------------------------------------

    @Test
    fun `cover candidate chain picks first usable url and skips unsupported schemes`() {
        assertEquals(
            "https://p1.music.126.net/cover.jpg",
            resolvePlaybackCloudArtworkUrl(
                listOf(null, "content://media/local", "https://p1.music.126.net/cover.jpg")
            ),
        )
        assertEquals(
            "http://p1.music.126.net/uri.jpg",
            resolvePlaybackCloudArtworkUrl(listOf("file:///tmp/a.jpg", "http://p1.music.126.net/uri.jpg")),
        )
        assertNull(resolvePlaybackCloudArtworkUrl(listOf(null, "content://media/1", " ")))
    }

    @Test
    fun `normalize cloud artwork url accepts http https and protocol relative only`() {
        assertEquals("https://a/b.jpg", normalizePlaybackCloudArtworkUrl(" https://a/b.jpg "))
        assertEquals("http://a/b.jpg", normalizePlaybackCloudArtworkUrl("http://a/b.jpg"))
        assertEquals("https://a/b.jpg", normalizePlaybackCloudArtworkUrl("//a/b.jpg"))
        assertNull(normalizePlaybackCloudArtworkUrl("content://media/1"))
        assertNull(normalizePlaybackCloudArtworkUrl("file:///tmp/cover.jpg"))
        assertNull(normalizePlaybackCloudArtworkUrl("  "))
        assertNull(normalizePlaybackCloudArtworkUrl(null))
    }

    @Test
    fun `empty artwork bytes decode to null`() {
        assertNull(decodePlaybackCloudArtwork(ByteArray(0)))
    }

    // ---------------------------------------------------------------------------------------
    // Comment UI state mapping
    // ---------------------------------------------------------------------------------------

    @Test
    fun `first page maps hot and latest lists and dedupes next page`() {
        val page =
            NeteaseCommentPage(
                totalCount = 5,
                hotComments = listOf(comment(id = 1L, content = "hot")),
                comments = listOf(comment(id = 2L, content = "latest")),
                hasMore = true,
                cursor = "cursor-1",
            )
        val state =
            CloudCommentsUiState(songId = 99L, sort = CloudCommentSort.Latest)
                .withFirstPage(page)
        assertEquals(CloudCommentsPhase.Ready, state.phase)
        assertEquals(2, state.visibleComments.single().commentId.toInt())
        assertEquals(5, state.displayCount)
        assertTrue(state.canLoadMore)

        val next =
            page.copy(
                comments =
                    listOf(
                        comment(id = 2L, content = "duplicate"),
                        comment(id = 3L, content = "new"),
                    ),
                hasMore = false,
                cursor = "",
            )
        val merged = state.withNextPage(next)
        assertEquals(listOf(2L, 3L), merged.visibleComments.map { it.commentId })
        assertFalse(merged.canLoadMore)
        assertEquals(5, merged.totalCount)
        assertNull(merged.notice)
    }

    @Test
    fun `sort switch clears previous lists and sets loading`() {
        val state =
            CloudCommentsUiState(songId = 99L)
                .withFirstPage(
                    NeteaseCommentPage(
                        totalCount = 3,
                        hotComments = listOf(comment(id = 1L)),
                        comments = listOf(comment(id = 2L)),
                    )
                )
                .withSort(CloudCommentSort.Latest)
        assertEquals(CloudCommentSort.Latest, state.sort)
        assertEquals(CloudCommentsPhase.Loading, state.phase)
        assertTrue(state.hotComments.isEmpty())
        assertTrue(state.latestComments.isEmpty())
        assertFalse(state.canLoadMore)
    }

    // ---------------------------------------------------------------------------------------
    // Controller behavior
    // ---------------------------------------------------------------------------------------

    @Test
    fun `controller loads comments and handles load more failure without clearing list`() {
        val gateway = FakeCommentGateway()
        gateway.pages[Pair(CloudCommentSort.Hot, null)] =
            NeteaseCommentPage(
                totalCount = 2,
                hotComments = listOf(comment(id = 10L, content = "hot comment")),
                comments = emptyList(),
            )
        gateway.pages[Pair(CloudCommentSort.Latest, null)] =
            NeteaseCommentPage(
                totalCount = 4,
                comments = listOf(comment(id = 20L, content = "first")),
                hasMore = true,
                cursor = "cursor-1",
            )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = PlaybackCloudCommentController(101L, gateway, scope, Messages)
        try {
            controller.loadFirstPage()
            assertEquals(CloudCommentsPhase.Ready, controller.state.phase)
            assertEquals(listOf(10L), controller.state.visibleComments.map { it.commentId })

            controller.selectSort(CloudCommentSort.Latest)
            assertEquals(listOf(20L), controller.state.visibleComments.map { it.commentId })
            assertTrue(controller.state.canLoadMore)

            gateway.failNextLoadMore = true
            controller.loadMore()
            assertEquals(CloudCommentsPhase.Ready, controller.state.phase)
            assertFalse(controller.state.loadingMore)
            assertEquals(listOf(20L), controller.state.visibleComments.map { it.commentId })
            assertEquals("评论加载失败", controller.state.notice)

            gateway.failNextLoadMore = false
            gateway.pages[Pair(CloudCommentSort.Latest, "cursor-1")] =
                NeteaseCommentPage(
                    totalCount = 4,
                    comments = listOf(comment(id = 21L, content = "second")),
                    hasMore = false,
                )
            controller.loadMore()
            assertEquals(listOf(20L, 21L), controller.state.visibleComments.map { it.commentId })
            assertFalse(controller.state.canLoadMore)
            assertNull(controller.state.notice)
        } finally {
            controller.dispose()
            scope.cancel()
        }
    }

    @Test
    fun `initial load error exposes retry state and retry recovers`() {
        val gateway = FakeCommentGateway()
        gateway.failFirstLoad = true
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = PlaybackCloudCommentController(102L, gateway, scope, Messages)
        try {
            controller.loadFirstPage()
            assertEquals(CloudCommentsPhase.Error, controller.state.phase)
            assertEquals("评论加载失败", controller.state.notice)

            gateway.failFirstLoad = false
            gateway.pages[Pair(CloudCommentSort.Hot, null)] =
                NeteaseCommentPage(totalCount = 1, hotComments = listOf(comment(id = 30L)))
            controller.loadFirstPage()
            assertEquals(CloudCommentsPhase.Ready, controller.state.phase)
            assertEquals(1, controller.state.visibleComments.size)
            assertNull(controller.state.notice)
        } finally {
            controller.dispose()
            scope.cancel()
        }
    }

    @Test
    fun `like uses gateway outcome and keeps count when API omits it`() {
        val gateway = FakeCommentGateway()
        gateway.pages[Pair(CloudCommentSort.Hot, null)] =
            NeteaseCommentPage(
                totalCount = 1,
                hotComments = listOf(comment(id = 40L, liked = false, likedCount = 2)),
            )
        gateway.likeOutcome = CloudCommentLikeOutcome(liked = true, likedCount = null)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = PlaybackCloudCommentController(103L, gateway, scope, Messages)
        try {
            controller.loadFirstPage()
            controller.likeComment(controller.state.visibleComments.single())
            assertTrue(controller.state.visibleComments.single().liked)
            assertEquals(3, controller.state.visibleComments.single().likedCount)
            assertTrue(controller.state.pendingLikes.isEmpty())
            assertTrue(gateway.lastLikedValue == true)

            gateway.failLike = true
            controller.likeComment(controller.state.visibleComments.single())
            assertEquals("点赞失败", controller.state.notice)
            assertTrue(controller.state.pendingLikes.isEmpty())
        } finally {
            controller.dispose()
            scope.cancel()
        }
    }

    @Test
    fun `posting inserts returned comment clears composer and reports failure`() {
        val gateway = FakeCommentGateway()
        gateway.pages[Pair(CloudCommentSort.Hot, null)] =
            NeteaseCommentPage(
                totalCount = 1,
                hotComments = listOf(comment(id = 50L, content = "original")),
            )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = PlaybackCloudCommentController(104L, gateway, scope, Messages)
        try {
            controller.loadFirstPage()
            controller.replyTo(controller.state.visibleComments.single())
            controller.updateDraft("  reply body  ")
            controller.sendComment()
            assertEquals("", controller.state.draft)
            assertNull(controller.state.replyTarget)
            assertFalse(controller.state.sending)
            assertEquals(1, controller.state.latestComments.size)
            assertEquals("reply body", gateway.postedContent)
            assertEquals(50L, gateway.postedReplyTo)
            assertEquals("评论已发布", controller.state.notice)

            controller.updateDraft("")
            controller.sendComment()
            assertEquals(1, controller.state.latestComments.size)

            gateway.failPost = true
            controller.replyTo(controller.state.visibleComments.first())
            controller.updateDraft("will fail")
            controller.sendComment()
            assertFalse(controller.state.sending)
            assertEquals("评论发送失败", controller.state.notice)
            assertEquals("will fail", controller.state.draft)
        } finally {
            controller.dispose()
            scope.cancel()
        }
    }

    private fun comment(
        id: Long,
        content: String = "content-$id",
        liked: Boolean = false,
        likedCount: Int = 0,
    ): NeteaseComment =
        NeteaseComment(
            commentId = id,
            nickname = "user-$id",
            content = content,
            timeStr = "2026-12-19",
            liked = liked,
            likedCount = likedCount,
            replyCount = 0,
        )

    private class FakeCommentGateway : CloudCommentGateway {
        val pages = mutableMapOf<Pair<CloudCommentSort, String?>, NeteaseCommentPage>()
        var lastLikedValue: Boolean = false
        var likeOutcome = CloudCommentLikeOutcome(liked = true)
        var failFirstLoad = false
        var failNextLoadMore = false
        var failLike = false
        var failPost = false
        var postedContent: String? = null
        var postedReplyTo: Long? = null

        override suspend fun loadComments(
            songId: Long,
            sort: CloudCommentSort,
            cursor: String?,
        ): NeteaseCommentPage {
            if (cursor == null && failFirstLoad) error("评论加载失败")
            if (cursor != null && failNextLoadMore) error("评论加载失败")
            return pages[Pair(sort, cursor)] ?: NeteaseCommentPage()
        }

        override suspend fun likeComment(
            songId: Long,
            commentId: Long,
            liked: Boolean,
        ): CloudCommentLikeOutcome {
            if (failLike) error("点赞失败")
            lastLikedValue = liked
            return likeOutcome.copy(liked = liked)
        }

        override suspend fun postComment(
            songId: Long,
            content: String,
            replyToCommentId: Long?,
        ): NeteaseComment {
            if (failPost) error("评论发送失败")
            postedContent = content
            postedReplyTo = replyToCommentId
            return NeteaseComment(
                commentId = 999L,
                nickname = "me",
                content = content,
                timeStr = "刚刚",
            )
        }
    }

    private companion object {
        val Messages =
            CloudCommentMessages(
                loadFailed = "评论加载失败",
                likeFailed = "点赞失败",
                sendFailed = "评论发送失败",
                sent = "评论已发布",
            )
    }
}
