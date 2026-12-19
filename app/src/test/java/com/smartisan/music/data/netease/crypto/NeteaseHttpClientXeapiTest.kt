package com.smartisan.music.data.netease.crypto

import com.smartisan.music.data.netease.NeteaseCrypto
import com.smartisan.music.data.netease.NeteaseHttpClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class NeteaseHttpClientXeapiTest {

    private class FixedKeyStore(private val state: XeapiKeyState?) : XeapiKeyStore {
        override suspend fun load(): XeapiKeyState? = state

        override suspend fun save(state: XeapiKeyState) = Unit
    }

    private fun parseForm(body: String): List<Pair<String, String>> =
        body.split('&')
            .filter { it.contains('=') }
            .map { part ->
                URLDecoder.decode(part.substringBefore('='), "UTF-8") to
                    URLDecoder.decode(part.substringAfter('='), "UTF-8")
            }

    private fun decryptLegacyEparams(value: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(NeteaseCrypto.XEAPI_KEY.toByteArray(), "AES"))
        val bytes = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return String(cipher.doFinal(bytes), Charsets.UTF_8)
    }

    private fun buildClient(
        server: MockWebServer,
        manager: XeapiKeyManager?,
    ): NeteaseHttpClient {
        val base = server.url("/").toString().trimEnd('/')
        return NeteaseHttpClient(
            cookieProvider = { "__csrf=csrf123; MUSIC_U=mu" },
            baseUrl = base,
            eapiBaseUrl = base,
            xeapiBaseUrl = base,
            osVersion = "14",
            deviceModel = "Pixel 8",
            deviceIdProvider = { "device-123" },
            clock = { 1_700_000_000_000L },
            requestIdSuffixGenerator = { 4321 },
            okHttpClient = OkHttpClient.Builder().build(),
            xeapiKeyManager = manager,
        )
    }

    @Test
    fun xeapiPostUsesBsv2BodyWhenKeyIsAvailable() = runBlocking {
        val server = MockWebServer()
        server.start()
        val serverPrivate = "5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val key = XeapiKeyState(
            version = "12",
            publicKey = Base64.getEncoder().encodeToString(X25519.publicKey(serverPrivate)),
            sk = "server-sk",
        )
        val manager = XeapiKeyManager(
            store = FixedKeyStore(key),
            deviceIdProvider = { "device-123" },
            registrar = XeapiKeyRegistrar { _, _ -> null },
        )
        val client = buildClient(server, manager)
        try {
            server.enqueue(MockResponse().setBody("""{"code":200}"""))

            val response = client.post("/xeapi/cloudsearch/v1", JSONObject("""{"id":123}"""))

            assertEquals(200, response.code)
            assertNull(client.lastXeapiKeyFailure)
            val recorded = server.takeRequest()
            val form = parseForm(recorded.body.readUtf8())
            assertEquals(listOf("B", "S", "R"), form.map { it.first })
            val values = form.toMap()
            assertFalse(values.containsKey("eparams"))

            val fixedKey = XeapiCrypto.hexToBytes(XeapiCrypto.AES_KEY_HEX)
            val sBytes = Base64.getDecoder().decode(values.getValue("S"))
            val clientPublic = sBytes.copyOfRange(0, 32)
            val iv = sBytes.copyOfRange(32, 44)
            val shared = X25519.sharedSecret(serverPrivate, clientPublic)
            val gcmPlain = XeapiCrypto.aesGcmDecrypt(
                sBytes.copyOfRange(44, sBytes.size),
                XeapiCrypto.hkdf(shared, clientPublic),
                iv,
            )
            val sParts = String(gcmPlain, Charsets.UTF_8).split("|")
            assertEquals("android", sParts[1])
            assertEquals("server-sk", sParts[2])
            val encKey = Base64.getDecoder().decode(sParts[0])

            val bBlock = XeapiCrypto.aesEcbDecrypt(Base64.getDecoder().decode(values.getValue("B")), encKey)
            val xorKey = bBlock.copyOfRange(0, 16)
            val rotated = bBlock.copyOfRange(16, bBlock.size)
            val offset = (xorKey[0].toInt() and 0x0f) % rotated.size
            val unrotated = if (offset == 0) {
                rotated
            } else {
                rotated.copyOfRange(rotated.size - offset, rotated.size) +
                    rotated.copyOfRange(0, rotated.size - offset)
            }
            val xored = Base64.getDecoder().decode(unrotated)
            val innerCipher = ByteArray(xored.size) { index ->
                (xored[index].toInt() xor xorKey[index and 0x0f].toInt()).toByte()
            }
            val innerJson = JSONObject(
                String(XeapiCrypto.aesEcbDecrypt(innerCipher, fixedKey), Charsets.UTF_8),
            )
            assertEquals(
                "id=123",
                String(Base64.getDecoder().decode(innerJson.getString("body")), Charsets.UTF_8),
            )
            assertEquals(
                "12|",
                String(
                    XeapiCrypto.aesEcbDecrypt(Base64.getDecoder().decode(values.getValue("R")), fixedKey),
                    Charsets.UTF_8,
                ),
            )
            assertEquals("ENCRYPTED", recorded.getHeader("X-Client-Enc-State"))
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test
    fun xeapiPostFallsBackToLegacyEparamsWhenRegistrationFails() = runBlocking {
        val server = MockWebServer()
        server.start()
        val manager = XeapiKeyManager(
            store = FixedKeyStore(null),
            deviceIdProvider = { "device-123" },
            registrar = XeapiKeyRegistrar { _, _ -> throw IOException("key unavailable") },
        )
        val client = buildClient(server, manager)
        try {
            server.enqueue(MockResponse().setBody("""{"code":200}"""))
            val body = """{"id":123}"""

            val response = client.post("/xeapi/cloudsearch/v1", JSONObject(body))

            assertEquals(200, response.code)
            assertNotNull(client.lastXeapiKeyFailure)
            assertEquals("key unavailable", client.lastXeapiKeyFailure?.message)
            val form = parseForm(server.takeRequest().body.readUtf8()).toMap()
            assertTrue(form.containsKey("eparams"))
            assertEquals(body, decryptLegacyEparams(form.getValue("eparams")))
            assertFalse(form.containsKey("B"))
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test
    fun xeapiPostKeepsLegacyBodyWithoutKeyManager() = runBlocking {
        val server = MockWebServer()
        server.start()
        val client = buildClient(server, manager = null)
        try {
            server.enqueue(MockResponse().setBody("""{"code":200}"""))

            client.post("/xeapi/cloudsearch/v1", JSONObject("""{"id":123}"""))

            assertNull(client.lastXeapiKeyFailure)
            val form = parseForm(server.takeRequest().body.readUtf8()).toMap()
            assertEquals("""{"id":123}""", decryptLegacyEparams(form.getValue("eparams")))
        } finally {
            client.close()
            server.shutdown()
        }
    }
}
