package com.smartisan.music.data.netease.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Drives the WebView login lifecycle recovered from the APK (`Le62.t` + `Ld8` verification coroutine):
 * WebView page callbacks hand over cookies -> the first `MUSIC_U=` capture is verified through
 * [NeteaseAuthRepository.loginWithCookies] (which normalizes cookies, saves them through the shared
 * [NeteaseSessionStore] and validates the account) -> only a valid account becomes [NeteaseWebViewLoginState.Success].
 */
class NeteaseWebViewLoginController(private val auth: NeteaseAuthRepository) {
    private val _state = MutableStateFlow<NeteaseWebViewLoginState>(NeteaseWebViewLoginState.Idle)
    val state: StateFlow<NeteaseWebViewLoginState> = _state.asStateFlow()

    private var captured = false
    private var verificationJob: Job? = null

    /**
     * Called from the WebView page callbacks. Returns true when this call started a verification
     * attempt; like the APK's capture latch, later callbacks are ignored until [reset] (or [logout]).
     */
    fun onPageCookies(scope: CoroutineScope, cookies: String?): Boolean {
        if (captured || !NeteaseWebViewLogin.hasSessionCookie(cookies)) return false
        captured = true
        _state.value = NeteaseWebViewLoginState.Verifying
        verificationJob?.cancel()
        verificationJob = scope.launch { verify(cookies.orEmpty()) }
        return true
    }

    /**
     * Validates captured cookies through the shared auth repository and updates [state].
     * Never returns [NeteaseWebViewLoginState.Success] before the account/`loginWithCookies` call succeeds.
     */
    internal suspend fun verify(cookies: String): NeteaseWebViewLoginState {
        val next = try {
            val profile = withContext(Dispatchers.IO) { auth.loginWithCookies(cookies) }
            NeteaseWebViewLoginState.Success(profile)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            NeteaseWebViewLoginState.Error(
                error.message?.takeIf { it.isNotBlank() } ?: NeteaseWebViewLogin.MESSAGE_VERIFY_FAILED,
            )
        }
        _state.value = next
        return next
    }

    /**
     * Reports a WebView construction failure (missing provider, disabled WebView, ...) as a visible
     * error state so the login page never shows a blank frame and [reset] can rebuild the WebView.
     */
    fun onWebViewFailure(message: String? = null) {
        verificationJob?.cancel()
        verificationJob = null
        captured = false
        _state.value = NeteaseWebViewLoginState.Error(
            message?.takeIf { it.isNotBlank() } ?: NeteaseWebViewLogin.MESSAGE_WEBVIEW_UNAVAILABLE,
        )
    }

    /** Stops an in-flight verification without forgetting the capture latch. */
    fun cancel() {
        verificationJob?.cancel()
        verificationJob = null
        if (_state.value is NeteaseWebViewLoginState.Verifying) {
            _state.value = NeteaseWebViewLoginState.Idle
        }
    }

    /** Drops the capture latch and returns to [NeteaseWebViewLoginState.Idle] so a fresh WebView can retry. */
    fun reset() {
        verificationJob?.cancel()
        verificationJob = null
        captured = false
        _state.value = NeteaseWebViewLoginState.Idle
    }

    /** Clears the shared session store (same local logout path as QR/cookie login). */
    suspend fun logout() {
        cancel()
        withContext(Dispatchers.IO) { auth.logout() }
        captured = false
        _state.value = NeteaseWebViewLoginState.Idle
    }
}
