package com.smartisan.music.ui.components.cloud

import androidx.compose.runtime.Immutable
import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage

/** Sort modes exposed by the NetEase song comment endpoint. */
internal enum class CloudCommentSort(
    val requestValue: String,
) {
    Recommend(requestValue = "recommend"),
    Hot(requestValue = "hot"),
    Latest(requestValue = "latest"),
}

@Immutable
internal data class CloudCommentUi(
    val commentId: Long,
    val nickname: String,
    val content: String,
    val timeText: String,
    val likedCount: Int,
    val liked: Boolean,
    val replyCount: Int,
    val replyToNickname: String? = null,
    val replyToContent: String? = null,
) {
    val displayName: String
        get() = nickname.trim().ifBlank { "网易云用户" }

    val canLike: Boolean
        get() = commentId > 0L

    val canReply: Boolean
        get() = commentId > 0L
}

internal enum class CloudCommentsPhase {
    Loading,
    Ready,
    Error,
}

/**
 * UI state for the playback comment sheet. It only carries presentation data; network access
 * stays in the data layer and is triggered by the playback host.
 */
@Immutable
internal data class CloudCommentsUiState(
    val songId: Long = 0L,
    val sort: CloudCommentSort = CloudCommentSort.Hot,
    val phase: CloudCommentsPhase = CloudCommentsPhase.Loading,
    val hotComments: List<CloudCommentUi> = emptyList(),
    val latestComments: List<CloudCommentUi> = emptyList(),
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
    val cursor: String? = null,
    val loadingMore: Boolean = false,
    val replyTarget: CloudCommentUi? = null,
    val draft: String = "",
    val sending: Boolean = false,
    val pendingLikes: Set<Long> = emptySet(),
    val notice: String? = null,
) {
    val visibleComments: List<CloudCommentUi>
        get() =
            when (sort) {
                CloudCommentSort.Hot -> hotComments.ifEmpty { latestComments }
                CloudCommentSort.Recommend,
                CloudCommentSort.Latest -> latestComments.ifEmpty { hotComments }
            }

    val canLoadMore: Boolean
        get() =
            phase == CloudCommentsPhase.Ready &&
                hasMore &&
                !loadingMore &&
                sort != CloudCommentSort.Hot

    val canSend: Boolean
        get() = draft.isNotBlank() && !sending

    val displayCount: Int
        get() = totalCount.coerceAtLeast(visibleComments.size)
}

internal fun NeteaseComment.toCloudCommentUi(): CloudCommentUi? {
    if (commentId <= 0L) return null
    val cleanedContent = content.trim()
    if (cleanedContent.isEmpty()) return null
    return CloudCommentUi(
        commentId = commentId,
        nickname = nickname.trim(),
        content = cleanedContent,
        timeText = timeStr.trim(),
        likedCount = likedCount.coerceAtLeast(0),
        liked = liked,
        replyCount = replyCount.coerceAtLeast(0),
        replyToNickname = beRepliedNickname.trim().takeIf { it.isNotEmpty() },
        replyToContent = beRepliedContent.trim().takeIf { it.isNotEmpty() },
    )
}

internal fun mergeCloudComments(
    existing: List<CloudCommentUi>,
    incoming: List<CloudCommentUi>,
): List<CloudCommentUi> {
    if (incoming.isEmpty()) return existing
    val seenIds = existing.mapTo(HashSet()) { it.commentId }
    val additions = incoming.filter { it.commentId > 0L && seenIds.add(it.commentId) }
    return if (additions.isEmpty()) existing else existing + additions
}

internal fun CloudCommentsUiState.withFirstPage(page: NeteaseCommentPage): CloudCommentsUiState {
    val hot = page.hotComments.mapNotNull(NeteaseComment::toCloudCommentUi)
    val latest = page.comments.mapNotNull(NeteaseComment::toCloudCommentUi)
    return copy(
        phase = CloudCommentsPhase.Ready,
        hotComments = hot,
        latestComments = latest,
        totalCount = page.totalCount.coerceAtLeast(0),
        hasMore = page.hasMore,
        cursor = page.cursor.trim().takeIf { it.isNotEmpty() },
        loadingMore = false,
        notice = null,
    )
}

internal fun CloudCommentsUiState.withNextPage(page: NeteaseCommentPage): CloudCommentsUiState {
    val hot = page.hotComments.mapNotNull(NeteaseComment::toCloudCommentUi)
    val latest = page.comments.mapNotNull(NeteaseComment::toCloudCommentUi)
    val incoming = if (latest.isEmpty()) hot else latest
    return copy(
        phase = CloudCommentsPhase.Ready,
        hotComments = if (sort == CloudCommentSort.Hot) mergeCloudComments(hotComments, hot) else hotComments,
        latestComments =
            if (sort == CloudCommentSort.Hot) {
                latestComments
            } else {
                mergeCloudComments(latestComments, incoming)
            },
        totalCount = page.totalCount.coerceAtLeast(totalCount),
        hasMore = page.hasMore,
        cursor = page.cursor.trim().takeIf { it.isNotEmpty() },
        loadingMore = false,
        notice = null,
    )
}

internal fun CloudCommentsUiState.withLoadError(message: String): CloudCommentsUiState =
    copy(
        phase = CloudCommentsPhase.Error,
        loadingMore = false,
        notice = message,
    )

internal fun CloudCommentsUiState.withLoadMoreError(message: String): CloudCommentsUiState =
    copy(
        phase = CloudCommentsPhase.Ready,
        loadingMore = false,
        notice = message,
    )

internal fun CloudCommentsUiState.withPendingLike(
    commentId: Long,
    pending: Boolean,
): CloudCommentsUiState =
    copy(
        pendingLikes =
            if (pending) {
                pendingLikes + commentId
            } else {
                pendingLikes - commentId
            }
    )

internal fun CloudCommentsUiState.withLoadingMore(): CloudCommentsUiState =
    copy(loadingMore = true, notice = null)

internal fun CloudCommentsUiState.withSort(sort: CloudCommentSort): CloudCommentsUiState =
    copy(
        sort = sort,
        phase = CloudCommentsPhase.Loading,
        hotComments = emptyList(),
        latestComments = emptyList(),
        totalCount = 0,
        hasMore = false,
        cursor = null,
        loadingMore = false,
        notice = null,
    )

internal fun CloudCommentsUiState.withReplyTarget(target: CloudCommentUi?): CloudCommentsUiState =
    copy(replyTarget = target)

internal fun CloudCommentsUiState.withDraft(draft: String): CloudCommentsUiState =
    copy(draft = draft)

internal fun CloudCommentsUiState.withPosting(): CloudCommentsUiState =
    copy(sending = true, notice = null)

internal fun CloudCommentsUiState.withSendFailed(message: String): CloudCommentsUiState =
    copy(sending = false, notice = message)

internal fun CloudCommentsUiState.withPostedComment(comment: CloudCommentUi): CloudCommentsUiState {
    val alreadyPresent = latestComments.any { it.commentId == comment.commentId }
    return copy(
        phase = CloudCommentsPhase.Ready,
        latestComments = listOf(comment) + latestComments.filterNot { it.commentId == comment.commentId },
        totalCount = if (alreadyPresent) totalCount else totalCount + 1,
        draft = "",
        replyTarget = null,
        sending = false,
        notice = null,
    )
}

internal fun CloudCommentsUiState.withNotice(message: String?): CloudCommentsUiState =
    copy(notice = message)

internal fun CloudCommentsUiState.findCloudComment(commentId: Long): CloudCommentUi? =
    (hotComments + latestComments + listOfNotNull(replyTarget))
        .firstOrNull { it.commentId == commentId }

internal fun CloudCommentsUiState.withCommentLike(
    commentId: Long,
    liked: Boolean,
    likedCount: Int,
): CloudCommentsUiState {
    val normalizedCount = likedCount.coerceAtLeast(0)
    val transform: (CloudCommentUi) -> CloudCommentUi = { comment ->
        if (comment.commentId == commentId) {
            comment.copy(liked = liked, likedCount = normalizedCount)
        } else {
            comment
        }
    }
    return copy(
        hotComments = hotComments.map(transform),
        latestComments = latestComments.map(transform),
        replyTarget = replyTarget?.let(transform),
    )
}

internal fun normalizeCloudCommentDraft(draft: String): String = draft.trim()
