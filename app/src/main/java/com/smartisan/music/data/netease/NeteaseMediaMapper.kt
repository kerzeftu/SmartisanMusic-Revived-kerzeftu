package com.smartisan.music.data.netease

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.smartisan.music.data.netease.model.NeteaseJsonParser
import com.smartisan.music.data.netease.model.NeteaseTrack
import java.util.Locale

/**
 * APK `Lxz1.W` mapping from a NetEase track to a Media3 [MediaItem].
 *
 * Contract with playback (T05) and cloud UI (T04):
 * - mediaId is `netease:<songId>`;
 * - URI is `netease://track/<songId>`;
 * - extras carry the APK keys `com.smartisan.music.extra.NETEASE_*` on the [MediaMetadata]
 *   (Media3's extras carrier, matching the existing local-library items);
 * - the quality badge uses the APK rule: `maxBrLevel` in {lossless, hires, jyeffect, sky,
 *   jymaster} -> "flac", else `fee == 1` -> "vip", else no badge extra.
 *
 * Existing Media3 queue/player code is reused; this mapper only builds descriptors.
 */
object NeteaseMediaMapper {
    const val MEDIA_ID_PREFIX = "netease:"
    const val MEDIA_URI_PREFIX = "netease://track/"

    const val EXTRA_NETEASE_SONG_ID = "com.smartisan.music.extra.NETEASE_SONG_ID"
    const val EXTRA_NETEASE_ALBUM_ID = "com.smartisan.music.extra.NETEASE_ALBUM_ID"
    const val EXTRA_NETEASE_ARTIST_ID = "com.smartisan.music.extra.NETEASE_ARTIST_ID"
    const val EXTRA_NETEASE_COVER_URL = "com.smartisan.music.extra.NETEASE_COVER_URL"
    const val EXTRA_NETEASE_FEE = "com.smartisan.music.extra.NETEASE_FEE"
    const val EXTRA_NETEASE_REASON = "com.smartisan.music.extra.NETEASE_REASON"
    const val EXTRA_AUDIO_QUALITY_BADGE = "com.smartisan.music.extra.AUDIO_QUALITY_BADGE"

    const val BADGE_FLAC = "flac"
    const val BADGE_VIP = "vip"

    fun mediaId(songId: Long): String = "$MEDIA_ID_PREFIX$songId"

    fun uri(songId: Long): Uri =
        Uri.Builder()
            .scheme("netease")
            .authority("track")
            .appendPath(songId.toString())
            .build()

    /** APK `xf3.j`: lowercase `maxBrLevel` values that render the FLAC badge. */
    fun isFlacLevel(maxBrLevel: String): Boolean =
        maxBrLevel.trim().lowercase(Locale.ROOT) in NeteaseJsonParser.FLAC_BADGE_LEVELS

    /** APK badge rule; `null` means the badge extra is not written. */
    fun qualityBadge(track: NeteaseTrack): String? = when {
        isFlacLevel(track.maxBrLevel) -> BADGE_FLAC
        track.fee == 1 -> BADGE_VIP
        else -> null
    }

    /**
     * APK extra values in key order (pure Kotlin so it is testable on the JVM; [extras] turns
     * it into the Android [Bundle]). Song id and fee are always present.
     */
    fun extrasValues(track: NeteaseTrack): Map<String, Any> {
        val values = LinkedHashMap<String, Any>()
        values[EXTRA_NETEASE_SONG_ID] = track.id
        if (track.album.id > 0L) {
            values[EXTRA_NETEASE_ALBUM_ID] = track.album.id
        }
        track.artists.firstOrNull()?.id?.takeIf { it > 0L }?.let {
            values[EXTRA_NETEASE_ARTIST_ID] = it
        }
        val cover = track.album.picUrl.trim()
        if (cover.isNotEmpty()) {
            values[EXTRA_NETEASE_COVER_URL] = cover
        }
        values[EXTRA_NETEASE_FEE] = track.fee
        val reason = track.recommendReason.trim()
        if (reason.isNotEmpty()) {
            values[EXTRA_NETEASE_REASON] = reason
        }
        qualityBadge(track)?.let { values[EXTRA_AUDIO_QUALITY_BADGE] = it }
        return values
    }

    /** Builds the APK extra bundle. Keys/count mirror `Lxz1.W`. */
    fun extras(track: NeteaseTrack): Bundle {
        val extras = Bundle()
        for ((key, value) in extrasValues(track)) {
            when (value) {
                is Long -> extras.putLong(key, value)
                is Int -> extras.putInt(key, value)
                is String -> extras.putString(key, value)
            }
        }
        return extras
    }

    fun toMediaItem(track: NeteaseTrack): MediaItem {
        require(track.id > 0L) { "Netease track must have a positive id" }
        val extras = extras(track)
        val artistName = track.artistName
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.name)
            .setArtist(artistName)
            .setAlbumTitle(track.album.name)
            .setAlbumArtist(artistName)
            .setExtras(Bundle(extras))
        if (track.durationMs > 0L) {
            metadataBuilder.setDurationMs(track.durationMs)
        }
        if (track.album.picUrl.isNotBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(track.album.picUrl))
        }
        return MediaItem.Builder()
            .setMediaId(mediaId(track.id))
            .setUri(uri(track.id))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun toMediaItems(tracks: List<NeteaseTrack>): List<MediaItem> =
        tracks.mapNotNull { track -> runCatching { toMediaItem(track) }.getOrNull() }

    /** Reads the song id back from mapper output (or T05-compatible items): extras -> mediaId. */
    fun songIdOf(item: MediaItem): Long? {
        item.mediaMetadata.extras?.let { extras ->
            if (extras.containsKey(EXTRA_NETEASE_SONG_ID)) {
                extras.getLong(EXTRA_NETEASE_SONG_ID, Long.MIN_VALUE)
                    .takeIf { it > 0L }
                    ?.let { return it }
            }
        }
        val id = item.mediaId.takeIf { it.startsWith(MEDIA_ID_PREFIX) }
            ?.removePrefix(MEDIA_ID_PREFIX)
            ?.substringBefore('?')
            ?.trim()
            ?.toLongOrNull()
        return id?.takeIf { it > 0L }
    }
}
