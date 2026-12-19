package com.smartisan.music.ui.settings.cloud

import android.content.Context
import com.smartisan.music.data.netease.cache.NeteaseCache
import com.smartisan.music.data.netease.model.NeteaseAudioQuality
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.settings.NeteasePreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * State of the "账号与在线音乐" settings surface: login summary, online audio
 * quality and the domestic-IP spoofing switch.
 */
data class NeteaseOnlineSettingsState(
    val isLoggedIn: Boolean = false,
    val nickname: String = "",
    val audioQuality: NeteaseAudioQuality = NeteaseAudioQuality.ExHigh,
    val useRealIp: Boolean = true,
    val customRealIp: String = "",
) {
    /** APK `online_account_title` / `online_account_not_logged_in`. */
    val accountSummary: String
        get() = if (isLoggedIn && nickname.isNotBlank()) nickname else NeteaseNotLoggedInSummary

    /** The quality row shows the selected title (APK `Lzj1` reads `rb3.d`, the title resource). */
    val audioQualitySummary: String
        get() = audioQuality.option.title
}

internal const val NeteaseNotLoggedInSummary = "未登录"

/**
 * One entry of the online quality picker. Titles and summaries mirror the APK
 * `online_quality_*` / `online_quality_*_summary` string resources, in the
 * order of `NeteaseAudioQuality`.
 */
data class NeteaseAudioQualityOption(
    val quality: NeteaseAudioQuality,
    val title: String,
    val summary: String,
)

val NeteaseAudioQualityOptions: List<NeteaseAudioQualityOption> = listOf(
    NeteaseAudioQualityOption(NeteaseAudioQuality.Standard, "标准 (128K)", "MP3 · 128kbps"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.Higher, "较高 (192K)", "MP3 · 192kbps"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.ExHigh, "极高 (320K)", "MP3 · 320kbps"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.Lossless, "无损 (FLAC)", "FLAC · 约 1000kbps"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.HiRes, "Hi-Res", "FLAC · 1600kbps+"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.JyEffect, "高清环绕声", "FLAC · 24bit/96kHz"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.Sky, "沉浸环绕声", "FLAC · 5.1 声道"),
    NeteaseAudioQualityOption(NeteaseAudioQuality.JyMaster, "超清母带", "FLAC · 24bit/192kHz"),
)

val NeteaseAudioQuality.option: NeteaseAudioQualityOption
    get() = NeteaseAudioQualityOptions.first { option -> option.quality == this }

/**
 * Result of clearing the online cache. [failedEntries] lists the stores that
 * could not be cleared (empty means success); the UI never reports a partial
 * clear as fully successful.
 */
data class NeteaseOnlineCacheClearResult(
    val failedEntries: List<String> = emptyList(),
) {
    val isSuccess: Boolean
        get() = failedEntries.isEmpty()
}

fun interface NeteaseOnlineCacheClearer {
    fun clear(): NeteaseOnlineCacheClearResult
}

/**
 * Persistence side of the online settings page. Production uses
 * [NeteasePreferencesStore] (the same `netease_preferences` DataStore read by
 * `playback/cloud`), so a saved value applies on the next cloud resolve.
 */
interface NeteaseOnlineSettingsSource {
    val snapshot: Flow<NeteasePreferencesSnapshot>
    suspend fun saveAudioQuality(quality: NeteaseAudioQuality)
    suspend fun saveUseRealIp(enabled: Boolean)
    suspend fun saveCustomRealIp(ip: String)
}

class NeteasePreferencesOnlineSettingsSource(
    private val preferences: NeteasePreferencesStore,
) : NeteaseOnlineSettingsSource {
    override val snapshot: Flow<NeteasePreferencesSnapshot>
        get() = preferences.snapshot

    override suspend fun saveAudioQuality(quality: NeteaseAudioQuality) {
        preferences.saveAudioQuality(quality)
    }

    override suspend fun saveUseRealIp(enabled: Boolean) {
        preferences.saveUseRealIp(enabled)
    }

    override suspend fun saveCustomRealIp(ip: String) {
        preferences.saveCustomRealIp(ip)
    }
}

fun NeteasePreferencesSnapshot.toNeteaseOnlineSettingsState(): NeteaseOnlineSettingsState =
    NeteaseOnlineSettingsState(
        isLoggedIn = isLoggedIn,
        nickname = profile?.nickname.orEmpty(),
        audioQuality = audioQuality,
        useRealIp = useRealIp,
        customRealIp = customRealIp,
    )

/**
 * Coordinates the online settings UI with the shared preferences store and the
 * online cache. Both setters write to the same DataStore read by
 * `NeteaseCloudPlaybackPolicy`, which reads the snapshot on every resolve.
 */
class NeteaseOnlineSettingsController(
    private val source: NeteaseOnlineSettingsSource,
    private val cacheClearer: NeteaseOnlineCacheClearer,
) {
    val state: Flow<NeteaseOnlineSettingsState> = source.snapshot
        .map { snapshot -> snapshot.toNeteaseOnlineSettingsState() }
        .distinctUntilChanged()

    suspend fun selectAudioQuality(quality: NeteaseAudioQuality) {
        source.saveAudioQuality(quality)
    }

    suspend fun setRealIpEnabled(enabled: Boolean) {
        source.saveUseRealIp(enabled)
    }

    suspend fun clearOnlineCache(): NeteaseOnlineCacheClearResult = cacheClearer.clear()

    companion object {
        fun fromContext(context: Context): NeteaseOnlineSettingsController {
            val appContext = context.applicationContext
            return NeteaseOnlineSettingsController(
                source = NeteasePreferencesOnlineSettingsSource(NeteasePreferencesStore(appContext)),
                cacheClearer = NeteaseOnlineCacheCleaner.create(appContext, NeteaseCache(appContext)),
            )
        }
    }
}
