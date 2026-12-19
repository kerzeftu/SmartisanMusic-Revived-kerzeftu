package com.smartisan.music.data.netease.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Drives the QR login lifecycle observed in the APK (`sf3` QR fragment):
 * request key -> show QR -> poll every 2.2s until 800/803 or failure.
 * 801 keeps the QR visible, 802 switches to "scanned, confirm on phone".
 */
class NeteaseQrLoginController(
    private val auth: NeteaseAuthRepository,
    private val pollIntervalMillis: Long = DEFAULT_POLL_INTERVAL_MILLIS,
) {
    private val _state = MutableStateFlow<NeteaseQrLoginState>(NeteaseQrLoginState.Idle)
    val state: StateFlow<NeteaseQrLoginState> = _state.asStateFlow()

    private var pollingJob: Job? = null

    /** Starts polling in [scope]; cancellation leaves the last state untouched until [reset]. */
    fun start(scope: CoroutineScope): Job {
        pollingJob?.cancel()
        return scope.launch { runToTerminal() }.also { pollingJob = it }
    }

    /** Runs the flow inline and returns the terminal state. */
    suspend fun run(): NeteaseQrLoginState = runToTerminal()

    private suspend fun runToTerminal(): NeteaseQrLoginState {
        _state.value = NeteaseQrLoginState.Loading
        val unikey = try {
            auth.requestQrKey()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            return fail(error.message ?: "无法获取登录二维码")
        }
        val qrUrl = NeteaseQrLogin.qrUrl(unikey)
        _state.value = NeteaseQrLoginState.WaitingScan(qrUrl, unikey)

        while (currentCoroutineContext().isActive) {
            delay(pollIntervalMillis)
            val result = try {
                auth.pollQrLogin(unikey)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                return fail(error.message ?: "登录失败，请重试")
            }
            val next = when (result) {
                is NeteaseQrPollResult.WaitingScan ->
                    NeteaseQrLoginState.WaitingScan(qrUrl, unikey)
                is NeteaseQrPollResult.WaitingConfirm ->
                    NeteaseQrLoginState.WaitingConfirm(qrUrl, unikey)
                NeteaseQrPollResult.Expired -> NeteaseQrLoginState.Expired
                is NeteaseQrPollResult.Success -> NeteaseQrLoginState.Success(result.profile)
                is NeteaseQrPollResult.Error -> NeteaseQrLoginState.Error(result.message)
            }
            _state.value = next
            if (next !is NeteaseQrLoginState.WaitingScan &&
                next !is NeteaseQrLoginState.WaitingConfirm
            ) {
                return next
            }
        }
        throw CancellationException("QR login polling cancelled")
    }

    private fun fail(message: String): NeteaseQrLoginState {
        val state = NeteaseQrLoginState.Error(message)
        _state.value = state
        return state
    }

    fun cancel() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun reset() {
        cancel()
        _state.value = NeteaseQrLoginState.Idle
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MILLIS = 2200L
    }
}
