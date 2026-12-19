package com.smartisan.music.data.netease.auth

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseQrLoginControllerTest {

    private fun withController(
        block: suspend (MockWebServer, NeteaseQrLoginController) -> Unit,
    ) = runBlocking {
        val server = MockWebServer()
        server.start()
        val store = InMemorySessionStore()
        val client = mockClient(server, store)
        val repository = NeteaseAuthRepository(client, store)
        val controller = NeteaseQrLoginController(repository, pollIntervalMillis = 1L)
        try {
            block(server, controller)
        } finally {
            controller.reset()
            client.close()
            server.shutdown()
        }
    }

    @Test
    fun runPollsUntilSuccessAfterScanAndConfirm() = withController { server, controller ->
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"qr-key"}"""))
        server.enqueue(MockResponse().setBody("""{"code":801}"""))
        server.enqueue(MockResponse().setBody("""{"code":802}"""))
        server.enqueue(
            MockResponse()
                .addHeader("Set-Cookie", "MUSIC_U=login-token; Path=/")
                .setBody("""{"code":803}"""),
        )
        server.enqueue(MockResponse().setBody(accountJson(userId = 66L, nickname = "扫码成功")))

        val terminal = controller.run()

        assertTrue(terminal is NeteaseQrLoginState.Success)
        val profile = (terminal as NeteaseQrLoginState.Success).profile
        assertEquals(66L, profile.userId)
        assertEquals("扫码成功", profile.nickname)
        assertEquals(terminal, controller.state.value)
        assertEquals(5, server.requestCount)
        assertEquals("/weapi/login/qrcode/unikey", server.takeRequest().path)
        assertEquals("/weapi/login/qrcode/client/login", server.takeRequest().path)
        assertEquals("/weapi/login/qrcode/client/login", server.takeRequest().path)
        assertEquals("/weapi/login/qrcode/client/login", server.takeRequest().path)
        assertEquals("/eapi/nuser/account/get", server.takeRequest().path)
    }

    @Test
    fun expiredQrStopsPolling() = withController { server, controller ->
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"qr-key"}"""))
        server.enqueue(MockResponse().setBody("""{"code":800}"""))

        val terminal = controller.run()

        assertEquals(NeteaseQrLoginState.Expired, terminal)
        assertEquals(NeteaseQrLoginState.Expired, controller.state.value)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun keyFetchFailureBecomesErrorState() = withController { server, controller ->
        server.enqueue(MockResponse().setBody("""{"code":400}"""))

        val terminal = controller.run()

        assertEquals(NeteaseQrLoginState.Error("二维码获取失败 (400)"), terminal)
        assertEquals(terminal, controller.state.value)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun pollErrorStopsWithMessage() = withController { server, controller ->
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"qr-key"}"""))
        server.enqueue(MockResponse().setBody("""{"code":500,"message":"服务不可用"}"""))

        val terminal = controller.run()

        assertEquals(NeteaseQrLoginState.Error("服务不可用"), terminal)
        assertEquals(2, server.requestCount)
    }
}
