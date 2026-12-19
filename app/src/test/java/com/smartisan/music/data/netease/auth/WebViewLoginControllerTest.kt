package com.smartisan.music.data.netease.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseWebViewLoginControllerTest {

    private fun withController(
        block: suspend CoroutineScope.(MockWebServer, InMemorySessionStore, NeteaseWebViewLoginController) -> Unit,
    ) = runBlocking {
        val server = MockWebServer()
        server.start()
        val store = InMemorySessionStore()
        val client = mockClient(server, store)
        val repository = NeteaseAuthRepository(client, store)
        val controller = NeteaseWebViewLoginController(repository)
        try {
            block(server, store, controller)
        } finally {
            controller.reset()
            client.close()
            server.shutdown()
        }
    }

    private suspend fun NeteaseWebViewLoginController.awaitTerminal(): NeteaseWebViewLoginState =
        state.first { it is NeteaseWebViewLoginState.Success || it is NeteaseWebViewLoginState.Error }

    @Test
    fun capturedCookiesVerifyThroughRepositoryAndPersistSession() = withController { server, store, controller ->
        server.enqueue(MockResponse().setBody(accountJson(userId = 88L, nickname = "网页登录")))

        assertTrue(controller.onPageCookies(this, "MUSIC_U=web-token; __csrf=web-csrf"))
        val terminal = controller.awaitTerminal()

        assertTrue(terminal is NeteaseWebViewLoginState.Success)
        val profile = (terminal as NeteaseWebViewLoginState.Success).profile
        assertEquals(88L, profile.userId)
        assertEquals("网页登录", profile.nickname)
        assertEquals(terminal, controller.state.value)
        assertEquals("MUSIC_U=web-token; __csrf=web-csrf", store.value().cookies)
        assertEquals(profile, store.value().profile)
        assertTrue(store.value().isLoggedIn)
        assertEquals(1, server.requestCount)
        assertEquals("/eapi/nuser/account/get", server.takeRequest().path)
    }

    @Test
    fun cookiesWithoutSessionMarkerAreIgnored() = withController { server, store, controller ->
        assertFalse(controller.onPageCookies(this, null))
        assertFalse(controller.onPageCookies(this, ""))
        assertFalse(controller.onPageCookies(this, "__csrf=only"))

        assertEquals(NeteaseWebViewLoginState.Idle, controller.state.value)
        assertEquals(0, server.requestCount)
        assertEquals("", store.value().cookies)
    }

    @Test
    fun invalidCookiesBecomeErrorWithoutFakeSuccess() = withController { server, store, controller ->
        server.enqueue(MockResponse().setBody("""{"code":-2,"message":"login expired"}"""))

        assertTrue(controller.onPageCookies(this, "MUSIC_U=expired; __csrf=web-csrf"))
        val terminal = controller.awaitTerminal()

        assertEquals(NeteaseWebViewLoginState.Error("登录凭据无效或已过期"), terminal)
        assertEquals(NeteaseWebViewLoginState.Error("登录凭据无效或已过期"), controller.state.value)
        assertEquals("MUSIC_U=expired; __csrf=web-csrf", store.value().cookies)
        assertNull(store.value().profile)
        assertFalse(store.value().isLoggedIn)
        assertEquals(1, server.requestCount)
        assertEquals("/eapi/nuser/account/get", server.takeRequest().path)
    }

    @Test
    fun captureLatchIgnoresRepeatsUntilReset() = withController { server, store, controller ->
        server.enqueue(MockResponse().setBody("""{"code":-2}"""))
        server.enqueue(MockResponse().setBody(accountJson(userId = 77L, nickname = "重试成功")))

        assertTrue(controller.onPageCookies(this, "MUSIC_U=first"))
        controller.awaitTerminal()
        assertFalse(controller.onPageCookies(this, "MUSIC_U=second"))
        assertEquals(1, server.requestCount)

        controller.reset()
        assertEquals(NeteaseWebViewLoginState.Idle, controller.state.value)
        assertTrue(controller.onPageCookies(this, "MUSIC_U=second"))
        val retried = controller.awaitTerminal()

        assertTrue(retried is NeteaseWebViewLoginState.Success)
        assertEquals(77L, (retried as NeteaseWebViewLoginState.Success).profile.userId)
        assertEquals("MUSIC_U=second", store.value().cookies)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun webViewFailureSurfacesErrorWithoutTouchingSession() = withController { server, store, controller ->
        controller.onWebViewFailure(null)

        assertEquals(
            NeteaseWebViewLoginState.Error(NeteaseWebViewLogin.MESSAGE_WEBVIEW_UNAVAILABLE),
            controller.state.value,
        )
        assertEquals(0, server.requestCount)
        assertEquals("", store.value().cookies)

        controller.onWebViewFailure("WebView 初始化失败")
        assertEquals(
            NeteaseWebViewLoginState.Error("WebView 初始化失败"),
            controller.state.value,
        )
        controller.reset()
        assertEquals(NeteaseWebViewLoginState.Idle, controller.state.value)
    }

    @Test
    fun logoutClearsSharedSessionAndAllowsFreshCapture() = withController { server, store, controller ->
        server.enqueue(MockResponse().setBody(accountJson(userId = 66L, nickname = "网页账号")))
        server.enqueue(MockResponse().setBody(accountJson(userId = 67L, nickname = "再次登录")))

        assertTrue(controller.onPageCookies(this, "MUSIC_U=web-token; __csrf=web-csrf"))
        controller.awaitTerminal()
        assertTrue(store.value().isLoggedIn)

        controller.logout()

        assertEquals(NeteaseWebViewLoginState.Idle, controller.state.value)
        assertEquals("", store.value().cookies)
        assertNull(store.value().profile)
        assertFalse(store.value().isLoggedIn)

        assertTrue(controller.onPageCookies(this, "MUSIC_U=next-token; __csrf=next-csrf"))
        val again = controller.awaitTerminal()

        assertTrue(again is NeteaseWebViewLoginState.Success)
        assertEquals(67L, (again as NeteaseWebViewLoginState.Success).profile.userId)
        assertEquals("MUSIC_U=next-token; __csrf=next-csrf", store.value().cookies)
    }
}
