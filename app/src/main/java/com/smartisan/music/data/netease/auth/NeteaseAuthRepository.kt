package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.NeteaseHttpClient
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import com.smartisan.music.data.netease.model.NeteaseUserProfile
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

/**
 * NetEase auth flows recovered from the baseline APK:
 * - QR key: `POST /weapi/login/qrcode/unikey {"type":1}`
 * - QR poll: `POST /weapi/login/qrcode/client/login {"key":unikey,"type":1}`
 * - account: `POST /eapi/nuser/account/get {}`
 * - refresh: `POST /weapi/login/token/refresh {}`
 * - logout: clears the 7 session keys locally, no network request
 */
class NeteaseAuthRepository(
    private val client: NeteaseHttpClient,
    private val store: NeteaseSessionStore,
) {
    val session: Flow<NeteasePreferencesSnapshot> get() = store.session

    suspend fun currentSession(): NeteasePreferencesSnapshot = store.currentSnapshot()

    suspend fun requestQrKey(): String {
        val body = client.post(PATH_QR_UNIKEY, JSONObject().put("type", 1)).body
        val code = body.optInt("code", -1)
        val unikey = body.optString("unikey", "").trim()
        if (code == 200 && unikey.isNotEmpty()) return unikey
        throw NeteaseAuthException("二维码获取失败 ($code)")
    }

    suspend fun pollQrLogin(unikey: String): NeteaseQrPollResult {
        val response = client.post(
            PATH_QR_POLL,
            JSONObject().put("key", unikey).put("type", 1),
        )
        val body = response.body
        val code = body.optInt("code", -1)
        val qrUrl = NeteaseQrLogin.qrUrl(unikey)
        return when (code) {
            800 -> NeteaseQrPollResult.Expired
            801 -> NeteaseQrPollResult.WaitingScan(qrUrl, unikey)
            802 -> NeteaseQrPollResult.WaitingConfirm(qrUrl, unikey)
            803 -> {
                val merged = NeteaseCookies.merge(
                    store.currentSnapshot().cookies,
                    response.setCookieHeaders(),
                )
                if (merged.isBlank()) throw IllegalStateException("未获取到登录凭据")
                NeteaseQrPollResult.Success(loginWithCookies(merged))
            }
            else -> {
                val message = body.optString("message", "").takeIf { it.isNotBlank() }
                    ?: "状态码 $code"
                NeteaseQrPollResult.Error(message)
            }
        }
    }

    suspend fun loginWithCookies(rawCookies: String): NeteaseUserProfile {
        val normalized = NeteaseCookies.normalizeInput(rawCookies)
        if (normalized.isBlank()) throw NeteaseAuthException("Cookie 不能为空")
        store.saveCookies(normalized)
        val profile = fetchAccount()
            ?: throw NeteaseAuthException("登录凭据无效或已过期")
        store.saveCookiesAndProfile(normalized, profile)
        return profile
    }

    suspend fun refreshSession(): NeteaseUserProfile {
        if (store.currentSnapshot().cookies.isBlank()) {
            throw NeteaseAuthException("当前未登录")
        }
        val refresh = client.post(PATH_REFRESH, JSONObject())
        val refreshed = mergeSetCookies(store.currentSnapshot().cookies, refresh.setCookieHeaders())
        if (refreshed.isNotBlank()) store.saveCookies(refreshed)
        val profile = fetchAccount()
            ?: throw NeteaseAuthException("会话已失效，请重新登录")
        store.saveCookiesAndProfile(store.currentSnapshot().cookies, profile)
        return profile
    }

    suspend fun logout() {
        store.clearSession()
    }

    private suspend fun fetchAccount(): NeteaseUserProfile? {
        val body = client.post(PATH_ACCOUNT, JSONObject()).body
        return NeteaseAccountParser.parse(body)
    }

    private fun mergeSetCookies(existing: String, setCookieHeaders: List<String>): String =
        if (setCookieHeaders.isEmpty()) existing else NeteaseCookies.merge(existing, setCookieHeaders)

    companion object {
        const val PATH_QR_UNIKEY = "/weapi/login/qrcode/unikey"
        const val PATH_QR_POLL = "/weapi/login/qrcode/client/login"
        const val PATH_ACCOUNT = "/eapi/nuser/account/get"
        const val PATH_REFRESH = "/weapi/login/token/refresh"
    }
}
