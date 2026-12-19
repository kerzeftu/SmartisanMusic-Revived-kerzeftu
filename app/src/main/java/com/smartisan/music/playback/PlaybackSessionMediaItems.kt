package com.smartisan.music.playback

import androidx.media3.common.MediaItem
import com.smartisan.music.data.netease.NeteaseMediaMapper
import com.smartisan.music.isExternalAudioLaunchItem

internal fun MediaItem.canResolveDirectSessionPlaybackItem(): Boolean {
    return isExternalAudioLaunchItem() || isResolvedCloudPlaybackItem()
}

/**
 * A cloud item that already carries a resolved http(s) playback URL from [NeteaseMediaMapper]-style
 * metadata is playable as-is; it must not be looked up in the local MediaStore index.
 */
private fun MediaItem.isResolvedCloudPlaybackItem(): Boolean {
    if (mediaMetadata.extras?.containsKey(NeteaseMediaMapper.EXTRA_NETEASE_SONG_ID) != true) {
        return false
    }
    val uri = localConfiguration?.uri ?: requestMetadata.mediaUri ?: return false
    return uri.scheme == "http" || uri.scheme == "https"
}

internal fun MediaItem.toDirectSessionPlaybackItemOrNull(): MediaItem? {
    return takeIf { it.canResolveDirectSessionPlaybackItem() }
}

internal fun List<MediaItem>.resolveDirectSessionPlaybackItemsOrNull(): MutableList<MediaItem>? {
    val resolvedItems = ArrayList<MediaItem>(size)
    for (item in this) {
        resolvedItems += item.toDirectSessionPlaybackItemOrNull() ?: return null
    }
    return resolvedItems
}
