package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import kotlinx.coroutines.flow.Flow

/** Domain failure with the same user-facing wording the APK uses. */
class NeteaseAuthException(message: String) : IllegalStateException(message)

/**
 * Session storage required by [NeteaseAuthRepository]. Implemented by
 * `com.smartisan.music.data.settings.NeteasePreferencesStore`.
 */
interface NeteaseSessionStore {
    val session: Flow<NeteasePreferencesSnapshot>
    suspend fun currentSnapshot(): NeteasePreferencesSnapshot
    suspend fun saveCookies(cookies: String)
    suspend fun saveCookiesAndProfile(cookies: String, profile: NeteaseUserProfile)
    suspend fun clearSession()
}

/** Result of one QR login poll (`sf3.m8657I`). */
sealed interface NeteaseQrPollResult {
    data class WaitingScan(val qrUrl: String, val unikey: String) : NeteaseQrPollResult
    data class WaitingConfirm(val qrUrl: String, val unikey: String) : NeteaseQrPollResult
    data object Expired : NeteaseQrPollResult
    data class Success(val profile: NeteaseUserProfile) : NeteaseQrPollResult
    data class Error(val message: String) : NeteaseQrPollResult
}

/** UI-facing QR login states (`id3/jd3/md3/ld3/hd3/kd3/gd3`). */
sealed interface NeteaseQrLoginState {
    data object Idle : NeteaseQrLoginState
    data object Loading : NeteaseQrLoginState
    data class WaitingScan(val qrUrl: String, val unikey: String) : NeteaseQrLoginState
    data class WaitingConfirm(val qrUrl: String, val unikey: String) : NeteaseQrLoginState
    data object Expired : NeteaseQrLoginState
    data class Success(val profile: NeteaseUserProfile) : NeteaseQrLoginState
    data class Error(val message: String) : NeteaseQrLoginState
}

/** QR content URL builder (`sf3.m8657I`: `/login?codekey=<unikey>`). */
object NeteaseQrLogin {
    const val LOGIN_URL_PREFIX = "https://music.163.com/login?codekey="

    fun qrUrl(unikey: String): String = LOGIN_URL_PREFIX + unikey
}
