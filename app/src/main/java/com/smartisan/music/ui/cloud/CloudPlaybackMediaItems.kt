package com.smartisan.music.ui.cloud

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.smartisan.music.data.netease.NeteaseMediaMapper
import com.smartisan.music.playback.cloud.NeteaseCloudPlaybackPolicyProvider

/**
 * Resolves a cloud track into a playable [MediaItem] through the recovered playback URL API.
 *
 * The media id and extras keep the NetEase song id so the existing playback screen can load
 * cloud lyrics, artwork and share links for the item. The URL resolution goes through the
 * online playback policy so the user's audio-quality and real-IP settings apply.
 */
internal suspend fun resolveCloudPlaybackMediaItem(context: Context, track: CloudTrack): MediaItem {
    val songId = track.id.toLongOrNull()?.takeIf { it > 0L } ?: error("无效的云音乐歌曲 ID")
    val playback =
        NeteaseCloudPlaybackPolicyProvider.get(context.applicationContext).resolve(songId)
    return buildCloudPlaybackMediaItem(track, songId, playback.url)
}

internal fun buildCloudPlaybackMediaItem(track: CloudTrack, songId: Long, url: String): MediaItem {
    require(songId > 0L) { "songId must be positive" }
    val coverUrl = track.coverUrl?.takeIf { it.isNotBlank() }
    val extras =
        Bundle().apply {
            putLong(NeteaseMediaMapper.EXTRA_NETEASE_SONG_ID, songId)
            coverUrl?.let { putString(NeteaseMediaMapper.EXTRA_NETEASE_COVER_URL, it) }
        }
    val artist = track.artists.filter { it.isNotBlank() }.joinToString(" / ").takeIf { it.isNotBlank() }
    val metadata =
        MediaMetadata.Builder()
            .setTitle(track.title)
            .setAlbumTitle(track.album)
            .setExtras(extras)
            .apply {
                artist?.let {
                    setArtist(it)
                    setAlbumArtist(it)
                }
                track.durationMillis?.takeIf { it > 0L }?.let { setDurationMs(it) }
                coverUrl?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
    return MediaItem.Builder()
        .setMediaId(NeteaseMediaMapper.mediaId(songId))
        .setUri(url)
        .setMediaMetadata(metadata)
        .build()
}
