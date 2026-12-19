package com.smartisan.music.ui.playback

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.platform.media.audioMediaItemUri
import com.smartisan.music.playback.LocalAudioLibrary
import java.util.Locale
import kotlin.math.roundToInt

internal fun Player?.snapshot(volume: Float = 1f): PlaybackScreenState {
    val player = this ?: return PlaybackScreenState()
    return PlaybackScreenState(
        mediaItem = player.currentMediaItem,
        isPlaying = player.isPlaying,
        playWhenReady = player.playWhenReady,
        isBuffering = player.playbackState == Player.STATE_BUFFERING,
        repeatMode = player.repeatMode,
        shuffleEnabled = player.shuffleModeEnabled,
        currentPositionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = player.duration.takeIf { it > 0L } ?: 0L,
        volume = volume,
    )
}

internal fun MediaItem.resolveDeleteTarget(): PlaybackDeleteTargetResult {
    val targetMediaId = mediaId.trim()
    if (targetMediaId.isEmpty()) {
        return PlaybackDeleteTargetResult.Unavailable
    }
    val audioQualityBadge =
        mediaMetadata.extras?.getString(LocalAudioLibrary.AudioQualityBadgeExtraKey)
    if (audioQualityBadge == LocalAudioLibrary.AudioQualityBadgeCue) {
        return PlaybackDeleteTargetResult.CueFile
    }
    val deleteUri =
        localConfiguration?.uri?.takeIf(Uri::isMediaStoreUri)
            ?: targetMediaId.toLongOrNull()?.let { id ->
                audioMediaItemUri(id)
            }
            ?: return PlaybackDeleteTargetResult.Unavailable
    return PlaybackDeleteTargetResult.Available(
        PlaybackDeleteTarget(
            mediaId = targetMediaId,
            uri = deleteUri,
        )
    )
}

internal data class PlaybackShareText(
    val subject: String,
    val body: String,
)

internal fun buildPlaybackShareText(
    title: String,
    artist: String,
    albumTitle: String? = null,
    link: String? = null,
): PlaybackShareText {
    val resolvedTitle = title.trim()
    val resolvedArtist = artist.trim()
    val resolvedAlbum = albumTitle?.trim()?.takeIf(String::isNotBlank)
    val resolvedLink = link?.trim()?.takeIf(String::isNotBlank)
    val subject =
        listOf(resolvedTitle, resolvedArtist)
            .filter(String::isNotBlank)
            .joinToString(" - ")
    val body =
        buildList {
                if (resolvedTitle.isNotBlank()) add(resolvedTitle)
                if (resolvedArtist.isNotBlank()) add(resolvedArtist)
                resolvedAlbum?.let { album -> add(album) }
                resolvedLink?.let { link -> add(link) }
            }
            .joinToString("\n")
    return PlaybackShareText(subject = subject, body = body)
}

internal fun resolvePlaybackShareLink(
    requestMediaUri: String?,
    localMediaUri: String?,
    additionalCandidates: List<String> = emptyList(),
): String? {
    return (listOf(requestMediaUri, localMediaUri) + additionalCandidates)
        .asSequence()
        .mapNotNull { candidate -> candidate?.trim()?.takeIf(String::isNotBlank) }
        .firstOrNull { candidate ->
            candidate.startsWith("http://", ignoreCase = true) ||
                candidate.startsWith("https://", ignoreCase = true)
        }
}

internal fun Context.tryShareAudio(mediaItem: MediaItem): Boolean {
    val fileShareIntent = mediaItem.createFileShareIntent(this)
    if (fileShareIntent != null && startShareActivity(fileShareIntent)) {
        return true
    }
    val shareText =
        mediaItem.toPlaybackShareText(
            unknownTitle = getString(R.string.unknown_song_title),
            unknownArtist = getString(R.string.unknown_artist),
        )
    return startShareActivity(createTextShareIntent(this, shareText))
}

internal fun MediaItem.toPlaybackShareText(
    unknownTitle: String,
    unknownArtist: String,
): PlaybackShareText {
    return buildPlaybackShareText(
        title = shareTitle(unknownTitle),
        artist = shareArtist(unknownArtist),
        albumTitle = mediaMetadata.albumTitle?.toString(),
        link = playbackShareLink(),
    )
}

private fun MediaItem.createFileShareIntent(context: Context): Intent? {
    val shareUri =
        localConfiguration?.uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            ?: return null
    val title = shareTitle(context.getString(R.string.unknown_song_title))
    val mimeType =
        sequenceOf(
                localConfiguration?.mimeType,
                runCatching { context.contentResolver.getType(shareUri) }.getOrNull(),
            )
            .mapNotNull { candidate ->
                candidate?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isShareableAudioMimeType)
            }
            .firstOrNull() ?: DefaultAudioShareMimeType
    val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            clipData = ClipData.newRawUri(title, shareUri)
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    return Intent.createChooser(sendIntent, context.getString(R.string.share)).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun createTextShareIntent(context: Context, shareText: PlaybackShareText): Intent {
    val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, shareText.subject)
            putExtra(Intent.EXTRA_TEXT, shareText.body)
            putExtra(Intent.EXTRA_TITLE, shareText.subject)
        }
    return Intent.createChooser(sendIntent, context.getString(R.string.share))
}

private fun Context.startShareActivity(intent: Intent): Boolean {
    return runCatching {
        startActivity(intent)
    }
        .isSuccess
}

private fun MediaItem.shareTitle(unknownTitle: String): String {
    return mediaMetadata.displayTitle?.toString()?.takeIf(String::isNotBlank)
        ?: mediaMetadata.title?.toString()?.takeIf(String::isNotBlank)
        ?: unknownTitle
}

private fun MediaItem.shareArtist(unknownArtist: String): String {
    return mediaMetadata.subtitle?.toString()?.takeIf(String::isNotBlank)
        ?: mediaMetadata.artist?.toString()?.takeIf(String::isNotBlank)
        ?: unknownArtist
}

internal fun MediaItem.playbackShareLink(): String? {
    val extras = mediaMetadata.extras
    val extraCandidates =
        extras?.keySet().orEmpty().mapNotNull { key ->
            runCatching { extras?.getString(key) }.getOrNull()
        }
    return resolvePlaybackShareLinkForSong(
        songId = playbackNeteaseSongId(),
        requestMediaUri = requestMetadata.mediaUri?.toString(),
        localMediaUri = localConfiguration?.uri?.toString(),
        additionalCandidates = extraCandidates,
    )
}

private fun Uri.isMediaStoreUri(): Boolean {
    return scheme == ContentResolver.SCHEME_CONTENT && authority == MediaStore.AUTHORITY
}

private fun String.isShareableAudioMimeType(): Boolean {
    return startsWith("audio/") || this in ShareableApplicationAudioMimeTypes
}

internal fun nextPlaybackRepeatMode(repeatMode: Int): Int {
    return when (repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
}

@DrawableRes
internal fun playbackRepeatButtonRes(repeatMode: Int): Int {
    return when (repeatMode) {
        Player.REPEAT_MODE_ONE -> R.drawable.btn_playing_repeat_on
        Player.REPEAT_MODE_ALL -> R.drawable.btn_playing_cycle_on
        else -> R.drawable.btn_playing_cycle_off
    }
}

internal fun repeatContentDescriptionRes(repeatMode: Int): Int {
    return when (repeatMode) {
        Player.REPEAT_MODE_ONE -> R.string.repeat_single
        Player.REPEAT_MODE_ALL -> R.string.repeat_all
        else -> R.string.repeat_none
    }
}

internal fun repeatToastRes(repeatMode: Int): Int = repeatContentDescriptionRes(repeatMode)

internal fun shuffleToastRes(shuffleEnabled: Boolean): Int {
    return if (shuffleEnabled) {
        R.string.shuffle_on
    } else {
        R.string.shuffle_off
    }
}

internal fun Context.musicStreamVolumeFraction(): Float {
    val audioManager = getSystemService(AudioManager::class.java) ?: return 1f
    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(0)
    return (currentVolume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
}

internal fun Context.setMusicStreamVolumeFraction(value: Float) {
    val audioManager = getSystemService(AudioManager::class.java) ?: return
    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val targetVolume =
        (value.coerceIn(0f, 1f) * maxVolume.toFloat()).roundToInt().coerceIn(0, maxVolume)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0)
}

internal fun Context.toast(stringRes: Int) {
    Toast.makeText(this, getString(stringRes), Toast.LENGTH_SHORT).show()
}

internal fun formatPlaybackTime(positionMs: Long): String {
    val totalSeconds = (positionMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds / 60L) % 60L
    val seconds = totalSeconds % 60L
    val secondsText = if (seconds < 10L) "0$seconds" else seconds.toString()
    return if (hours > 0L) {
        val minutesText = if (minutes < 10L) "0$minutes" else minutes.toString()
        "$hours:$minutesText:$secondsText"
    } else {
        "${totalSeconds / 60L}:$secondsText"
    }
}

internal fun fractionFromPosition(positionX: Float, trackWidthPx: Int): Float {
    if (trackWidthPx <= 0) return 0f
    return (positionX / trackWidthPx.toFloat()).coerceIn(0f, 1f)
}

private const val DefaultAudioShareMimeType = "audio/*"

private val ShareableApplicationAudioMimeTypes =
    setOf(
        "application/ogg",
        "application/x-ogg",
        "application/itunes",
    )
