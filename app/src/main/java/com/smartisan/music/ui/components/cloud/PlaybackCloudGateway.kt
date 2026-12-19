package com.smartisan.music.ui.components.cloud

import android.content.Context
import com.smartisan.music.data.netease.NeteaseRepositoryProvider
import com.smartisan.music.data.netease.model.NeteaseComment
import com.smartisan.music.data.netease.model.NeteaseCommentPage

/** Song-level like operations used by the cloud entry in the playback more-actions sheet. */
internal interface PlaybackCloudSongGateway {
    suspend fun isSongLiked(songId: Long): Boolean

    /** Sends the like/unlike request and returns the state that was successfully applied. */
    suspend fun setSongLiked(songId: Long, liked: Boolean): Boolean
}

/**
 * Production binding for the playback cloud interactions. It reuses the single NetEase
 * repository/provider (session, cache, client) so playback never grows a second network stack.
 * Failures propagate as [com.smartisan.music.data.netease.NeteaseApiException] or IO errors and
 * are surfaced by the controller; nothing here fabricates success.
 */
internal class NeteasePlaybackCloudGateway(
    context: Context,
) : CloudCommentGateway,
    PlaybackCloudSongGateway {
    private val repository = NeteaseRepositoryProvider.get(context.applicationContext)

    override suspend fun loadComments(
        songId: Long,
        sort: CloudCommentSort,
        cursor: String?,
    ): NeteaseCommentPage = repository.comments(songId, sort.requestValue, cursor)

    override suspend fun likeComment(
        songId: Long,
        commentId: Long,
        liked: Boolean,
    ): CloudCommentLikeOutcome {
        repository.likeComment(songId, commentId, liked)
        // The recovered APK endpoints report only success/failure; the controller recomputes the
        // local counter from the prior state when the response carries no count.
        return CloudCommentLikeOutcome(liked = liked, likedCount = null)
    }

    override suspend fun postComment(
        songId: Long,
        content: String,
        replyToCommentId: Long?,
    ): NeteaseComment? =
        repository.postComment(songId, content, replyToCommentId)

    override suspend fun isSongLiked(songId: Long): Boolean = repository.isSongLiked(songId, true)

    override suspend fun setSongLiked(songId: Long, liked: Boolean): Boolean {
        repository.likeSong(songId, liked)
        return liked
    }
}
