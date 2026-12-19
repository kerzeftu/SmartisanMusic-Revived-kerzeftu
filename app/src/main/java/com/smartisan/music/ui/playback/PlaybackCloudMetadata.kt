package com.smartisan.music.ui.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.parseEmbeddedLyricsText

internal const val NeteaseSongIdExtraKey = "com.smartisan.music.extra.NETEASE_SONG_ID"
internal const val PlaybackNeteaseMediaIdPrefix = "netease:"
private const val NeteaseSongIdShortExtraKey = "netease_song_id"
private const val PlaybackNeteaseUriScheme = "netease"

/**
 * Resolves the NetEase song id that identifies a cloud track across media items, queue entries and
 * share/lyrics requests. The extra value wins, then the stable `netease:<id>` media id, then a
 * `netease://track/<id>` uri.
 */
internal fun resolvePlaybackNeteaseSongId(
    mediaId: String?,
    uriCandidates: List<String>,
    extraSongId: Long?,
): Long? {
    extraSongId?.takeIf { it > 0L }?.let { return it }
    mediaId
        ?.trim()
        ?.takeIf { it.startsWith(PlaybackNeteaseMediaIdPrefix, ignoreCase = true) }
        ?.substring(PlaybackNeteaseMediaIdPrefix.length)
        ?.substringBefore('?')
        ?.substringBefore('#')
        ?.trim()
        ?.toLongOrNull()
        ?.takeIf { it > 0L }
        ?.let { return it }
    uriCandidates.asSequence().mapNotNull { candidate ->
        candidate.trim().takeIf { it.startsWith("$PlaybackNeteaseUriScheme:", ignoreCase = true) }
    }.mapNotNull(::songIdFromNeteaseUri).firstOrNull()?.let { return it }
    return null
}

internal fun neteaseSongPageUrl(songId: Long): String {
    return "https://music.163.com/song?id=$songId"
}

internal fun MediaItem.playbackNeteaseSongId(): Long? {
    val extras = mediaMetadata.extras
    val extraSongId =
        extras?.extraLongOrNull(NeteaseSongIdExtraKey)
            ?: extras?.extraLongOrNull(NeteaseSongIdShortExtraKey)
    return resolvePlaybackNeteaseSongId(
        mediaId = mediaId,
        uriCandidates =
            listOfNotNull(
                localConfiguration?.uri?.toString(),
                requestMetadata.mediaUri?.toString(),
            ),
        extraSongId = extraSongId,
    )
}

internal fun resolvePlaybackShareLinkForSong(
    songId: Long?,
    requestMediaUri: String?,
    localMediaUri: String?,
    additionalCandidates: List<String> = emptyList(),
): String? {
    songId?.takeIf { it > 0L }?.let { return neteaseSongPageUrl(it) }
    return resolvePlaybackShareLink(
        requestMediaUri = requestMediaUri,
        localMediaUri = localMediaUri,
        additionalCandidates = additionalCandidates,
    )
}

internal fun parsePlaybackLyricsText(rawText: String?): EmbeddedLyrics? {
    return parseEmbeddedLyricsText(rawText = rawText, hintedByKey = true)
}

private fun songIdFromNeteaseUri(uri: String): Long? {
    val withoutQuery = uri.substringBefore('?').substringBefore('#').trimEnd('/')
    val pathStart = withoutQuery.indexOf("://")
    val tail =
        if (pathStart >= 0) {
            withoutQuery.substring(pathStart + 3)
        } else {
            withoutQuery.substringAfter(':', "")
        }
    return tail.substringAfterLast('/').toLongOrNull()?.takeIf { it > 0L }
}

private fun Bundle.extraLongOrNull(key: String): Long? {
    if (!containsKey(key)) {
        return null
    }
    getLong(key, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let { return it }
    getInt(key, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }?.let { return it.toLong() }
    return runCatching { getString(key)?.trim()?.toLongOrNull() }.getOrNull()
}
