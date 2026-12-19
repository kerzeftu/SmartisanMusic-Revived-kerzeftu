package com.smartisan.music.ui.components.cloud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Result of a like/unlike request; count is null when the API does not report it. */
internal data class CloudCommentLikeOutcome(
    val liked: Boolean,
    val likedCount: Int? = null,
)

/**
 * Network seam for the playback comment sheet. The production implementation maps to the shared
 * NetEase repository (single cache/session); tests use an in-memory fake.
 */
internal interface CloudCommentGateway {
    suspend fun loadComments(
        songId: Long,
        sort: CloudCommentSort,
        cursor: String?,
    ): NeteaseCommentPage

    suspend fun likeComment(
        songId: Long,
        commentId: Long,
        liked: Boolean,
    ): CloudCommentLikeOutcome

    suspend fun postComment(
        songId: Long,
        content: String,
        replyToCommentId: Long?,
    ): NeteaseComment?
}

internal data class CloudCommentMessages(
    val loadFailed: String,
    val likeFailed: String,
    val sendFailed: String,
    val sent: String,
)

/**
 * Owns the comment sheet state machine and async operations for one cloud song. All UI entry points
 * are synchronous; failures are surfaced in [CloudCommentsUiState.notice] instead of fake success.
 */
internal class PlaybackCloudCommentController(
    private val songId: Long,
    private val gateway: CloudCommentGateway,
    private val scope: CoroutineScope,
    private val messages: CloudCommentMessages,
) {
    var state by mutableStateOf(CloudCommentsUiState(songId = songId))
        private set

    private var disposed = false
    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var sendJob: Job? = null
    private val likeJobs = mutableMapOf<Long, Job>()
    private var loadGeneration = 0

    /** Loads the first page for the current sort (also used by the error-state retry button). */
    fun loadFirstPage() {
        if (songId <= 0L || disposed) return
        loadJob?.cancel()
        moreJob?.cancel()
        val sort = state.sort
        val generation = ++loadGeneration
        state =
            state.copy(
                phase = CloudCommentsPhase.Loading,
                hotComments = emptyList(),
                latestComments = emptyList(),
                totalCount = 0,
                hasMore = false,
                cursor = null,
                loadingMore = false,
                notice = null,
            )
        loadJob =
            scope.launch {
                try {
                    val page = gateway.loadComments(songId, sort, null)
                    if (!disposed && generation == loadGeneration && state.sort == sort) {
                        state = state.withFirstPage(page)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (!disposed && generation == loadGeneration && state.sort == sort) {
                        state = state.withLoadError(error.userMessage(messages.loadFailed))
                    }
                }
            }
    }

    fun selectSort(sort: CloudCommentSort) {
        if (sort == state.sort || disposed) return
        loadJob?.cancel()
        moreJob?.cancel()
        state = state.withSort(sort)
        loadFirstPage()
    }

    fun loadMore() {
        if (!state.canLoadMore || disposed) return
        val sort = state.sort
        val cursor = state.cursor
        val generation = loadGeneration
        state = state.withLoadingMore()
        moreJob?.cancel()
        moreJob =
            scope.launch {
                try {
                    val page = gateway.loadComments(songId, sort, cursor)
                    if (!disposed && generation == loadGeneration && state.sort == sort) {
                        state = state.withNextPage(page)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (!disposed && generation == loadGeneration && state.sort == sort) {
                        state = state.withLoadMoreError(error.userMessage(messages.loadFailed))
                    }
                }
            }
    }

    fun updateDraft(draft: String) {
        if (disposed || state.sending) return
        state = state.withDraft(draft)
    }

    fun replyTo(comment: CloudCommentUi) {
        if (disposed || !comment.canReply) return
        state = state.withReplyTarget(comment)
    }

    fun cancelReply() {
        if (disposed) return
        state = state.withReplyTarget(null)
    }

    fun dismissNotice() {
        if (disposed) return
        state = state.withNotice(null)
    }

    fun likeComment(comment: CloudCommentUi) {
        if (disposed || !comment.canLike || comment.commentId in state.pendingLikes) return
        val targetLiked = !comment.liked
        state = state.withPendingLike(comment.commentId, true)
        val job =
            scope.launch {
                try {
                    val outcome = gateway.likeComment(songId, comment.commentId, targetLiked)
                    if (disposed) return@launch
                    val current = state.findCloudComment(comment.commentId) ?: comment
                    val fallbackCount =
                        (current.likedCount + if (outcome.liked) 1 else -1).coerceAtLeast(0)
                    state =
                        state
                            .withCommentLike(
                                commentId = comment.commentId,
                                liked = outcome.liked,
                                likedCount = outcome.likedCount?.coerceAtLeast(0) ?: fallbackCount,
                            )
                            .withPendingLike(comment.commentId, false)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (disposed) return@launch
                    state =
                        state
                            .withPendingLike(comment.commentId, false)
                            .withNotice(error.userMessage(messages.likeFailed))
                } finally {
                    likeJobs.remove(comment.commentId)
                }
            }
        likeJobs[comment.commentId] = job
    }

    fun sendComment() {
        val content = state.draft.trim()
        if (disposed || content.isEmpty() || state.sending) return
        val replyToCommentId = state.replyTarget?.commentId
        state = state.withPosting()
        sendJob?.cancel()
        sendJob =
            scope.launch {
                try {
                    val posted = gateway.postComment(songId, content, replyToCommentId)
                    if (disposed) return@launch
                    val ui = posted?.toCloudCommentUi()
                    if (ui != null) {
                        state = state.withPostedComment(ui).withNotice(messages.sent)
                    } else {
                        // The API reported success without returning the new comment body: clear the
                        // composer and count it, but never fabricate a comment row.
                        state =
                            state.copy(
                                    draft = "",
                                    replyTarget = null,
                                    sending = false,
                                    totalCount = state.totalCount + 1,
                                )
                                .withNotice(messages.sent)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (disposed) return@launch
                    state = state.withSendFailed(error.userMessage(messages.sendFailed))
                }
            }
    }

    /** Cancels in-flight work when the playback screen or the current song goes away. */
    fun dispose() {
        disposed = true
        loadGeneration++
        loadJob?.cancel()
        moreJob?.cancel()
        sendJob?.cancel()
        likeJobs.values.toList().forEach { it.cancel() }
        likeJobs.clear()
    }
}

private fun Throwable.userMessage(fallback: String): String =
    message?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
