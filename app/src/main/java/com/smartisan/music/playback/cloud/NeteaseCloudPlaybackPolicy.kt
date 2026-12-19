package com.smartisan.music.playback.cloud

import com.smartisan.music.data.netease.NeteaseApiException
import com.smartisan.music.data.netease.NeteaseRepository
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot

/**
 * The online-music preferences that influence cloud playback at resolve time.
 */
data class NeteaseCloudPlaybackSnapshot(
    val audioQuality: NeteaseAudioQuality = NeteaseAudioQuality.ExHigh,
    val useRealIp: Boolean = true,
    val customRealIp: String = "",
)

fun NeteasePreferencesSnapshot.toCloudPlaybackSnapshot(): NeteaseCloudPlaybackSnapshot =
    NeteaseCloudPlaybackSnapshot(
        audioQuality = audioQuality,
        useRealIp = useRealIp,
        customRealIp = customRealIp,
    )

/**
 * Result of one cloud playback resolve.
 *
 * [requestedQuality] is the snapshot/override quality that started the chain,
 * [actualQuality] is parsed from the response `level` (falling back to the
 * candidate that succeeded), and [qualityFallback] is true when a fallback
 * candidate (ExHigh/Standard) produced the URL instead of [requestedQuality].
 * [snapshot] is the audio quality / real-IP snapshot active for the request.
 */
data class NeteaseCloudPlaybackResolution(
    val songId: Long,
    val url: String,
    val requestedQuality: NeteaseAudioQuality,
    val actualQuality: NeteaseAudioQuality,
    val qualityFallback: Boolean,
    val level: String,
    val bitrate: Long,
    val isFreeTrial: Boolean,
    val snapshot: NeteaseCloudPlaybackSnapshot,
)

fun interface NeteaseCloudPlaybackSession {
    suspend fun current(): NeteaseCloudPlaybackSnapshot
}

/**
 * Single playback-policy entry for cloud songs.
 *
 * Reads the current audio-quality / real-IP snapshot on every call, then asks
 * [NeteaseRepository.playbackUrl] for the requested quality. When the API
 * answers without a usable URL (API-level failure, [NeteaseApiException]) the
 * fallback chain mirrors APK `Lsf3.M`: requested -> ExHigh -> Standard, with
 * duplicates removed. Transport failures (e.g. `IOException`) are not API
 * answers and propagate immediately, matching the APK's outer catch. When every
 * candidate fails the last API error is rethrown; no success is fabricated.
 */
class NeteaseCloudPlaybackPolicy(
    private val repository: NeteaseRepository,
    private val session: NeteaseCloudPlaybackSession,
) {
    suspend fun snapshot(): NeteaseCloudPlaybackSnapshot = session.current()

    suspend fun resolve(
        songId: Long,
        quality: NeteaseAudioQuality? = null,
        forceRefresh: Boolean = false,
    ): NeteaseCloudPlaybackResolution {
        require(songId > 0L) { "songId must be positive" }
        val snapshot = session.current()
        val requested = quality ?: snapshot.audioQuality
        var lastApiError: NeteaseApiException? = null
        for (candidate in fallbackChain(requested)) {
            val info = try {
                repository.playbackUrl(
                    songId = songId,
                    quality = candidate,
                    forceRefresh = forceRefresh,
                )
            } catch (error: NeteaseApiException) {
                lastApiError = error
                continue
            }
            if (info.url.isBlank()) {
                lastApiError = NeteaseApiException(200, NoPlayableSourceMessage)
                continue
            }
            return NeteaseCloudPlaybackResolution(
                songId = songId,
                url = info.url,
                requestedQuality = requested,
                actualQuality = parseQuality(info.level) ?: candidate,
                qualityFallback = candidate != requested,
                level = info.level,
                bitrate = info.bitrate,
                isFreeTrial = info.isFreeTrial,
                snapshot = snapshot,
            )
        }
        throw lastApiError ?: NeteaseApiException(200, NoPlayableSourceMessage)
    }

    companion object {
        const val NoPlayableSourceMessage = "当前歌曲暂无可用播放源（可能受版权或会员限制）"

        /** APK `Lsf3.M`: requested, then ExHigh unless already requested, then Standard unless already requested. */
        fun fallbackChain(requested: NeteaseAudioQuality): List<NeteaseAudioQuality> = buildList {
            add(requested)
            if (requested != NeteaseAudioQuality.ExHigh) add(NeteaseAudioQuality.ExHigh)
            if (requested != NeteaseAudioQuality.Standard) add(NeteaseAudioQuality.Standard)
        }

        /** Maps a response `level` such as `exhigh`/`lossless` to the enum; null when unknown. */
        fun parseQuality(level: String): NeteaseAudioQuality? {
            val normalized = level.trim().lowercase()
            if (normalized.isEmpty()) return null
            return NeteaseAudioQuality.entries.firstOrNull { quality ->
                quality.preferenceValue == normalized || quality.apiValue == normalized
            }
        }
    }
}
