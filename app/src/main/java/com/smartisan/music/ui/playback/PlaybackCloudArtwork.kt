package com.smartisan.music.ui.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.MediaItem
import com.smartisan.music.data.netease.NeteaseMediaMapper
import kotlinx.coroutines.CancellationException

internal const val CloudArtworkMaxSize = 512

/**
 * Resolves the remote NetEase cover URL attached to a cloud playback item. Local items return null
 * so the existing embedded-artwork path stays untouched.
 */
internal fun MediaItem.playbackCloudArtworkUrl(): String? {
    if (playbackNeteaseSongId() == null) return null
    val extras = mediaMetadata.extras
    return resolvePlaybackCloudArtworkUrl(
        listOf(
            extras?.getString(NeteaseMediaMapper.EXTRA_NETEASE_COVER_URL),
            extras?.getString(PlaybackCloudArtworkUrlExtraKey),
            mediaMetadata.artworkUri?.toString(),
        )
    )
}

/** Picks the first usable cover candidate; kept pure so the URL fallback chain is unit-tested on JVM. */
internal fun resolvePlaybackCloudArtworkUrl(candidates: List<String?>): String? =
    candidates.asSequence().mapNotNull(::normalizePlaybackCloudArtworkUrl).firstOrNull()

internal fun normalizePlaybackCloudArtworkUrl(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        else -> null
    }
}

/**
 * Loads and decodes a cloud cover through the injected byte loader (backed by the shared NetEase
 * cover cache in production). Network or decode failures degrade to null so the playback screen
 * keeps its neutral artwork placeholder.
 */
internal suspend fun loadPlaybackCloudArtwork(
    mediaItem: MediaItem,
    maxSize: Int = CloudArtworkMaxSize,
    loadBytes: suspend (String) -> ByteArray?,
): ImageBitmap? {
    val url = mediaItem.playbackCloudArtworkUrl() ?: return null
    val bytes =
        try {
            loadBytes(url)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        } ?: return null
    return decodePlaybackCloudArtwork(bytes, maxSize)
}

internal suspend fun loadPlaybackCloudArtwork(
    context: Context,
    mediaItem: MediaItem,
    maxSize: Int = CloudArtworkMaxSize,
): ImageBitmap? =
    loadPlaybackCloudArtwork(mediaItem, maxSize) { url ->
        com.smartisan.music.data.netease.NeteaseRepositoryProvider.get(context).artwork(url)
    }

internal fun decodePlaybackCloudArtwork(
    bytes: ByteArray,
    maxSize: Int = CloudArtworkMaxSize,
): ImageBitmap? {
    if (bytes.isEmpty() || maxSize <= 0) return null
    return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null
            var sampleSize = 1
            while (width / sampleSize > maxSize || height / sampleSize > maxSize) {
                sampleSize *= 2
            }
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
        .getOrNull()
        ?.asImageBitmap()
        ?.also { it.prepareToDraw() }
}

private const val PlaybackCloudArtworkUrlExtraKey = "netease_cover_url"
