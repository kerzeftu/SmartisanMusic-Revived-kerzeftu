package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.model.NeteaseUserProfile

/**
 * WebView login constants and cookie capture rules recovered from the baseline APK `Llc3`
 * (`WebViewClient.doUpdateVisitedHistory` / `onPageFinished` -> `Le62.t`):
 * - login page: `https://music.163.com/m/login`
 * - cookie source: `CookieManager.getCookie("https://music.163.com")`, falling back to the
 *   loaded page URL only when the origin lookup returns nothing
 * - session marker: `MUSIC_U=`
 * - verifying copy: `检测到登录凭据，正在验证账号…`
 */
object NeteaseWebViewLogin {
    const val LOGIN_URL = "https://music.163.com/m/login"
    const val COOKIE_ORIGIN = "https://music.163.com"
    const val SESSION_COOKIE_MARKER = "MUSIC_U="
    const val MESSAGE_VERIFYING = "检测到登录凭据，正在验证账号…"
    const val MESSAGE_VERIFY_FAILED = "登录验证失败"
    const val MESSAGE_WEBVIEW_UNAVAILABLE = "网页登录组件不可用，请稍后重试"

    /** User agent the APK applies to the login WebView (`Chrome/124.0.0.0 Mobile`). */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7 Pro) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    /** Mirrors `Le62.t`: any cookie list containing the `MUSIC_U=` session marker starts verification. */
    fun hasSessionCookie(cookies: String?): Boolean =
        !cookies.isNullOrBlank() && cookies.contains(SESSION_COOKIE_MARKER)

    /**
     * Mirrors `Le62.t`'s cookie lookup order: ask the WebView for the music.163.com origin first and
     * only fall back to the currently loaded page URL when the origin lookup came back empty.
     */
    fun resolveCookie(fetch: (String) -> String?, pageUrl: String?): String? {
        val origin = fetch(COOKIE_ORIGIN)
        if (!origin.isNullOrBlank()) return origin
        val page = pageUrl?.trim().orEmpty()
        if (page.isEmpty()) return null
        return fetch(page)
    }
}

/** UI-facing WebView login states; `Success` is only produced after the account check passed. */
sealed interface NeteaseWebViewLoginState {
    data object Idle : NeteaseWebViewLoginState
    data object Verifying : NeteaseWebViewLoginState
    data class Success(val profile: NeteaseUserProfile) : NeteaseWebViewLoginState
    data class Error(val message: String) : NeteaseWebViewLoginState
}
