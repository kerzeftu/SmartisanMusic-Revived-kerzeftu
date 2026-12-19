package com.smartisan.music.ui.playback

import android.content.Context
import androidx.media3.common.MediaItem
import com.smartisan.music.data.netease.NeteaseRepositoryProvider
import com.smartisan.music.playback.EmbeddedLyrics
import kotlinx.coroutines.CancellationException

/**
 * Loads NetEase cloud lyrics through the shared repository/cache (no second lyrics cache) and
 * parses the raw LRC into the same [EmbeddedLyrics] model the local playback lyrics use.
 *
 * Network failures or missing lyrics degrade to null so the playback screen keeps its existing
 * no-lyrics fallback copy.
 */
internal suspend fun loadPlaybackCloudLyrics(
    context: Context,
    mediaItem: MediaItem,
): EmbeddedLyrics? {
    return loadPlaybackCloudLyrics(mediaItem) { songId ->
        NeteaseRepositoryProvider.get(context)
            .lyrics(songId)
            .rawLyric
    }
}

internal suspend fun loadPlaybackCloudLyrics(
    mediaItem: MediaItem,
    loadRawLyrics: suspend (Long) -> String?,
): EmbeddedLyrics? {
    val songId = mediaItem.playbackNeteaseSongId() ?: return null
    val rawLyric =
        try {
            loadRawLyrics(songId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    return parsePlaybackLyricsText(rawLyric)
}
