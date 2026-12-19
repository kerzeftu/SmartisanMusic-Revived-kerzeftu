package com.smartisan.music.data.netease.crypto

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
import java.util.Base64

class XeapiKeyManagerTest {

    private class InMemoryKeyStore(initial: XeapiKeyState? = null) : XeapiKeyStore {
        var state: XeapiKeyState? = initial
        var saves: Int = 0

        override suspend fun load(): XeapiKeyState? = state

        override suspend fun save(state: XeapiKeyState) {
            this.state = state
            saves++
        }
    }

    private fun parseForm(body: String): List<Pair<String, String>> =
        body.split('&')
            .filter { it.contains('=') }
            .map { part ->
                URLDecoder.decode(part.substringBefore('='), "UTF-8") to
                    URLDecoder.decode(part.substringAfter('='), "UTF-8")
            }

    @Test
    fun getOrRegisterUsesCachedKeyWithoutCallingRegistrar() = runBlocking {
        val cached = XeapiKeyState("v1", "pub", "sk")
        val store = InMemoryKeyStore(cached)
        var calls = 0
        val manager = XeapiKeyManager(
            store = store,
            deviceIdProvider = { "device-1" },
            registrar = XeapiKeyRegistrar { _, _ ->
                calls++
                null
            },
        )

        assertEquals(cached, manager.getOrRegister())
        assertEquals(0, calls)
    }

    @Test
    fun registerMergesPartialResponseWithCachedKey() = runBlocking {
        val old = XeapiKeyState("old-version", "old-public-key", "old-sk")
        val store = InMemoryKeyStore(old)
        val calls = mutableListOf<Pair<String, String>>()
        val manager = XeapiKeyManager(
            store = store,
            deviceIdProvider = { "device-9" },
            registrar = XeapiKeyRegistrar { deviceId, version ->
                calls += deviceId to version
                XeapiKeyRegistration(version = "new-version", publicKey = "", sk = null)
            },
        )

        val result = manager.register()

        assertEquals(listOf("device-9" to "old-version"), calls)
        assertNotNull(result)
        assertEquals("new-version", result!!.version)
        assertEquals("old-public-key", result.publicKey)
        assertEquals("old-sk", result.sk)
        assertEquals(result, store.state)
        assertEquals(1, store.saves)
    }

    @Test
    fun registerReplacesProvidedFields() = runBlocking {
        val store = InMemoryKeyStore(XeapiKeyState("old", "old-pub", "old-sk"))
        val manager = XeapiKeyManager(
            store = store,
            deviceIdProvider = { "device-1" },
            registrar = XeapiKeyRegistrar { _, _ ->
                XeapiKeyRegistration("v2", "new-pub", "new-sk")
            },
        )

        val result = manager.register()

        assertEquals(XeapiKeyState("v2", "new-pub", "new-sk"), result)
        assertEquals(XeapiKeyState("v2", "new-pub", "new-sk"), store.state)
    }

    @Test
    fun incompleteRegistrationReturnsNullAndRecordsFailure() = runBlocking {
        val store = InMemoryKeyStore(null)
        val logs = mutableListOf<String>()
        val manager = XeapiKeyManager(
            store = store,
            deviceIdProvider = { "device-1" },
            registrar = XeapiKeyRegistrar { _, _ ->
                XeapiKeyRegistration("v1", "pub", null)
            },
            logger = { message, _ -> logs += message },
        )

        val result = manager.getOrRegister()

        assertNull(result)
        assertNotNull(manager.lastError)
        assertEquals(0, store.saves)
        assertTrue(logs.contains("Security key registration unavailable"))
    }

    @Test
    fun registrationExceptionReturnsNullAndIsObservable() = runBlocking {
        val store = InMemoryKeyStore(null)
        val manager = XeapiKeyManager(
            store = store,
            deviceIdProvider = { "device-1" },
            registrar = XeapiKeyRegistrar { _, _ -> throw IOException("network down") },
        )

        val result = manager.getOrRegister()

        assertNull(result)
        assertEquals("network down", manager.lastError?.message)
    }

    @Test
    fun defaultRegistrarSendsRecoveredSignedFormAndDecryptsResponse() = runBlocking {
        val server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().build()
        try {
            val responseJson = """{"version":"v9","publicKey":"cHVibGlj","sk":"c2s="}"""
            val encryptedData = Base64.getEncoder().encodeToString(
                XeapiCrypto.aesEcbEncrypt(
                    responseJson.toByteArray(Charsets.UTF_8),
                    XeapiCrypto.hexToBytes(XeapiCrypto.AES_KEY_HEX),
                ),
            )
            server.enqueue(MockResponse().setBody("""{"code":200,"data":{"encryptedData":"$encryptedData"}}"""))
            val registrar = DefaultXeapiKeyRegistrar(
                okHttpClient = client,
                clock = { 1_700_000_000_000L },
                keyUrl = server.url("/api/gorilla/anti/crawler/security/key/get").toString(),
            )

            val result = registrar.register(deviceId = "device-1", currentKeyVersion = "v0")

            assertNotNull(result)
            assertEquals("v9", result!!.version)
            assertEquals("cHVibGlj", result.publicKey)
            assertEquals("c2s=", result.sk)

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/api/gorilla/anti/crawler/security/key/get", recorded.path)
            assertEquals(
                DefaultXeapiKeyRegistrar.KEY_REGISTRATION_USER_AGENT,
                recorded.getHeader("User-Agent"),
            )
            assertEquals("deviceId=device-1", recorded.getHeader("Cookie"))
            val form = parseForm(recorded.body.readUtf8())
            assertEquals(
                listOf(
                    "appVersion",
                    "currentKeyVersion",
                    "deviceId",
                    "nonce",
                    "os",
                    "requestType",
                    "signature",
                    "t1",
                    "t2",
                    "timestamp",
                    "uid",
                ),
                form.map { it.first },
            )
            val values = form.toMap()
            assertEquals("9.5.61", values["appVersion"])
            assertEquals("v0", values["currentKeyVersion"])
            assertEquals("device-1", values["deviceId"])
            assertEquals("android", values["os"])
            assertEquals("active", values["requestType"])
            assertEquals("", values["t1"])
            assertEquals("", values["t2"])
            assertEquals("", values["uid"])
            assertEquals("1700000000000", values["timestamp"])
            val nonce = values.getValue("nonce")
            assertEquals(16, nonce.length)
            assertTrue(nonce.all { it in '0'..'9' })
            val expectedSignature = Base64.getEncoder().encodeToString(
                XeapiCrypto.hmacSha256(
                    DefaultXeapiKeyRegistrar.SIGNING_KEY.toByteArray(Charsets.UTF_8),
                    ("1700000000000" + nonce).toByteArray(Charsets.UTF_8),
                ),
            )
            assertEquals(expectedSignature, values["signature"])
        } finally {
            client.dispatcher.executorService.shutdown()
            server.shutdown()
        }
    }

    @Test
    fun defaultRegistrarReportsHttpCodeAndPayloadErrors() = runBlocking {
        val server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().build()
        try {
            val registrar = DefaultXeapiKeyRegistrar(
                okHttpClient = client,
                clock = { 1L },
                keyUrl = server.url("/key/get").toString(),
            )

            server.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
            try {
                registrar.register("device-1", "v0")
                fail("expected HTTP error")
            } catch (error: IllegalStateException) {
                assertEquals("Key fetch HTTP 500", error.message)
            }

            server.enqueue(MockResponse().setBody("""{"code":400,"message":"bad"}"""))
            try {
                registrar.register("device-1", "v0")
                fail("expected code error")
            } catch (error: IllegalStateException) {
                assertEquals("Key fetch code 400", error.message)
            }

            server.enqueue(MockResponse().setBody("""{"code":200,"data":{}}"""))
            try {
                registrar.register("device-1", "v0")
                fail("expected missing encryptedData error")
            } catch (error: IllegalStateException) {
                assertEquals("Missing encryptedData", error.message)
            }
        } finally {
            client.dispatcher.executorService.shutdown()
            server.shutdown()
        }
    }

    @Test
    fun defaultRegistrarOmitsCookieForEmptyDeviceId() = runBlocking {
        val server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().build()
        try {
            val responseJson = """{"version":"v1","publicKey":"pub","sk":"sk"}"""
            val encryptedData = Base64.getEncoder().encodeToString(
                XeapiCrypto.aesEcbEncrypt(
                    responseJson.toByteArray(Charsets.UTF_8),
                    XeapiCrypto.hexToBytes(XeapiCrypto.AES_KEY_HEX),
                ),
            )
            server.enqueue(MockResponse().setBody("""{"code":200,"data":{"encryptedData":"$encryptedData"}}"""))
            val registrar = DefaultXeapiKeyRegistrar(
                okHttpClient = client,
                clock = { 1L },
                keyUrl = server.url("/key/get").toString(),
            )

            assertNotNull(registrar.register("", "v0"))

            val recorded = server.takeRequest()
            assertNull(recorded.getHeader("Cookie"))
        } finally {
            client.dispatcher.executorService.shutdown()
            server.shutdown()
        }
    }
}
