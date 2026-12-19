package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.NeteaseCrypto
import com.smartisan.music.data.netease.NeteaseHttpClient
import com.smartisan.music.data.netease.model.NeteasePreferencesSnapshot
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class NeteaseHttpClientTest {

    private fun parseForm(body: String): Map<String, String> =
        body.split('&')
            .filter { it.contains('=') }
            .associate { part ->
                val key = part.substringBefore('=')
                val value = part.substringAfter('=')
                URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            }

    private fun decryptEcbHex(value: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"))
        val bytes = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return String(cipher.doFinal(bytes))
    }

    private fun withServer(block: suspend (MockWebServer, InMemorySessionStore, NeteaseHttpClient) -> Unit) =
        runBlocking {
            val server = MockWebServer()
            server.start()
            val store = InMemorySessionStore(
                NeteasePreferencesSnapshot(cookies = "__csrf=csrf123; MUSIC_U=mu"),
            )
            val client = mockClient(server, store)
            try {
                block(server, store, client)
            } finally {
                client.close()
                server.shutdown()
            }
        }

    @Test
    fun weapiPostSendsFormEncryptionWebHeadersAndKeepsCookies() = withServer { server, _, client ->
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"u1"}"""))

        val response = client.post("/weapi/login/token/refresh", JSONObject().put("type", 1))

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/weapi/login/token/refresh", recorded.path)
        val form = parseForm(recorded.body.readUtf8())
        assertTrue(form.getValue("params").isNotEmpty())
        assertEquals(256, form.getValue("encSecKey").length)
        assertFalse(form.containsKey("type"))
        val cookie = recorded.getHeader("Cookie")!!
        assertTrue(cookie.startsWith("__csrf=csrf123; MUSIC_U=mu; os=pc; "))
        assertTrue(cookie.contains("appver=3.0.1.201552"))
        assertTrue(recorded.getHeader("User-Agent")!!.contains("Chrome/124.0.0.0"))
        assertEquals("https://music.163.com", recorded.getHeader("Referer"))
        assertEquals(200, response.code)
        assertEquals(200, response.httpCode)
        assertEquals("u1", response.body.getString("unikey"))
    }

    @Test
    fun qrCodeRequestOmitsStoredCookies() = withServer { server, _, client ->
        server.enqueue(MockResponse().setBody("""{"code":801}"""))

        client.post("/weapi/login/qrcode/client/login", JSONObject().put("key", "k"))

        val recorded = server.takeRequest()
        assertEquals(NeteaseHttpClient.WEB_OS_SUFFIX, recorded.getHeader("Cookie"))
    }

    @Test
    fun eapiPostUsesAndroidCookiesNoRefererAndReturnsSetCookies() = withServer { server, _, client ->
        server.enqueue(
            MockResponse()
                .addHeader("Set-Cookie", "MUSIC_U=fresh; Path=/; HttpOnly")
                .setBody("""{"code":200}"""),
        )

        val response = client.post("/eapi/nuser/account/get", JSONObject())

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/eapi/nuser/account/get", recorded.path)
        val form = parseForm(recorded.body.readUtf8())
        assertTrue(form.getValue("params").all { it in "0123456789ABCDEF" })
        assertEquals(
            "NeteaseMusic/9.0.90 (Linux; U; Android 14; zh_CN; Pixel 8)",
            recorded.getHeader("User-Agent"),
        )
        assertNull(recorded.getHeader("Referer"))
        assertEquals(
            "__csrf=csrf123; MUSIC_U=mu; os=android; appver=9.0.90; osver=14",
            recorded.getHeader("Cookie"),
        )
        assertNull(recorded.getHeader("X-Real-IP"))
        assertEquals(listOf("MUSIC_U=fresh; Path=/; HttpOnly"), response.setCookieHeaders())
    }

    @Test
    fun xeapiPostSendsEParamsAndEncryptedHeaders() = withServer { server, _, client ->
        server.enqueue(MockResponse().setBody("""{"code":200}"""))
        val body = """{"id":123}"""

        client.post("/xeapi/cloudsearch/v1", JSONObject(body))

        val recorded = server.takeRequest()
        val form = parseForm(recorded.body.readUtf8())
        val eparams = form.getValue("eparams")
        assertTrue(eparams.all { it in "0123456789ABCDEF" })
        assertEquals(body, decryptEcbHex(eparams, NeteaseCrypto.XEAPI_KEY))
        assertEquals("ENCRYPTED", recorded.getHeader("X-Client-Enc-State"))
        assertEquals("true", recorded.getHeader("x-aeapi"))
        assertEquals("9.5.61", recorded.getHeader("x-appver"))
        assertEquals("device-123", recorded.getHeader("x-deviceid"))
        assertEquals("android", recorded.getHeader("x-os"))
        assertEquals("14", recorded.getHeader("x-osver"))
        assertEquals("1700000000", recorded.getHeader("x-buildver"))
        assertEquals("mu", recorded.getHeader("x-music-u"))
        assertTrue(
            recorded.getHeader("Cookie")!!.startsWith(
                "os=android; osver=14; appver=9.5.61; deviceId=device-123; sDeviceId=device-123; buildver=1700000000; ",
            ),
        )
        assertTrue(recorded.getHeader("User-Agent")!!.startsWith("NeteaseMusic/9.5.61.260802021928(9005061)"))
    }

    @Test
    fun logicalErrorReturnsBodyWhileEmptyAndNonJsonThrow() = withServer { server, _, client ->
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"code":-460,"message":"cheating"}"""))
        val response = client.post("/weapi/foo", JSONObject())
        assertEquals(-460, response.code)
        assertEquals(400, response.httpCode)

        server.enqueue(MockResponse().setBody(""))
        try {
            client.post("/weapi/foo", JSONObject())
            fail("expected IOException for empty body")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("Empty response body"))
        }

        server.enqueue(MockResponse().setBody("<html>oops</html>"))
        try {
            client.post("/weapi/foo", JSONObject())
            fail("expected IOException for non-JSON body")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("Invalid JSON response"))
        }
    }
}
