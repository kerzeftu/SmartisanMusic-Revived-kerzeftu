package com.smartisan.music.data.netease.crypto

import android.content.Context
import com.smartisan.music.data.netease.NeteaseHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64

/**
 * Registration transport (`p000.bm.u`). Returns the decrypted payload; the
 * payload's `sk` may be absent when the server only rotates the version/public
 * key. Implementations should throw on transport/protocol failures.
 */
fun interface XeapiKeyRegistrar {
    suspend fun register(deviceId: String, currentKeyVersion: String): XeapiKeyRegistration?
}

/**
 * XEAPI key registration endpoint recovered from `p000.bm.u`.
 */
class DefaultXeapiKeyRegistrar(
    private val okHttpClient: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
    private val keyUrl: String = KEY_REGISTRATION_URL,
    private val userAgent: String = KEY_REGISTRATION_USER_AGENT,
) : XeapiKeyRegistrar {

    override suspend fun register(deviceId: String, currentKeyVersion: String): XeapiKeyRegistration? {
        val nonce = buildString(16) {
            repeat(16) { append(random.nextInt(0, 10)) }
        }
        val timestamp = clock().toString()
        val signature = Base64.getEncoder().encodeToString(
            XeapiCrypto.hmacSha256(
                SIGNING_KEY.toByteArray(Charsets.UTF_8),
                (timestamp + nonce).toByteArray(Charsets.UTF_8),
            ),
        )
        val form = FormBody.Builder()
            .add("appVersion", APP_VERSION)
            .add("currentKeyVersion", currentKeyVersion)
            .add("deviceId", deviceId)
            .add("nonce", nonce)
            .add("os", "android")
            .add("requestType", "active")
            .add("signature", signature)
            .add("t1", "")
            .add("t2", "")
            .add("timestamp", timestamp)
            .add("uid", "")
            .build()
        val requestBuilder = Request.Builder()
            .url(keyUrl)
            .header("User-Agent", userAgent)
            .post(form)
        if (deviceId.isNotEmpty()) {
            requestBuilder.header("Cookie", "deviceId=" + deviceId)
        }
        val request = requestBuilder.build()
        return withContext(Dispatchers.IO) {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful || bodyText.isEmpty()) {
                    throw IllegalStateException("Key fetch HTTP " + response.code)
                }
                val json = JSONObject(bodyText)
                val code = json.optInt("code")
                if (code != 200) {
                    throw IllegalStateException("Key fetch code " + code)
                }
                val encryptedData = json.getJSONObject("data").optString("encryptedData", "")
                if (encryptedData.isEmpty()) {
                    throw IllegalStateException("Missing encryptedData")
                }
                XeapiCrypto.decryptKeyResponse(encryptedData)
            }
        }
    }

    companion object {
        const val KEY_REGISTRATION_URL =
            "https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get"
        const val APP_VERSION = "9.5.61"
        const val SIGNING_KEY =
            "mUHCwVNWJbunMqAHf5MImuirT6plvs6VSFW62MGHstFQxhBGdEoIhLItH3djc4+FB/OKty3+lL2rGeoFBpVe5g=="
        const val KEY_REGISTRATION_USER_AGENT =
            "NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android 12; HBN-AL00 Build/cd737a2.0)"
    }
}

/**
 * Key manager mirroring `p000.bm`:
 * - `X` / [cached]: load `{version, public_key, sk}` from [store].
 * - `Y` / [register]: call the registrar with the current version and merge a
 *   partial response with the cached values (empty `publicKey` falls back to
 *   the cached public key, missing `sk` falls back to the cached `sk`; the
 *   version is always taken from the response). A merged key is persisted only
 *   when both `publicKey` and `sk` are non-empty.
 * - `G` / [getOrRegister]: cached key first, otherwise register.
 *
 * Unlike the APK, failures are retained in [lastError] and reported through
 * [logger] so callers can expose the failure and fall back explicitly.
 */
class XeapiKeyManager(
    private val store: XeapiKeyStore,
    private val deviceIdProvider: () -> String,
    private val registrar: XeapiKeyRegistrar,
    private val logger: (String, Throwable?) -> Unit = { _, _ -> },
) {
    private val mutex = Mutex()

    @Volatile
    var lastError: Throwable? = null
        private set

    suspend fun cached(): XeapiKeyState? {
        return try {
            store.load()
        } catch (error: Throwable) {
            lastError = error
            null
        }
    }

    suspend fun getOrRegister(): XeapiKeyState? {
        cached()?.let { return it }
        return mutex.withLock {
            cached()?.let { return@withLock it }
            val state = registerInternal()
            if (state == null) {
                logger("Security key registration unavailable", lastError)
            }
            state
        }
    }

    suspend fun register(): XeapiKeyState? {
        return mutex.withLock { registerInternal() }
    }

    private suspend fun registerInternal(): XeapiKeyState? {
        val old = try {
            store.load()
        } catch (error: Throwable) {
            lastError = error
            logger("Failed to load cached XEAPI key", error)
            null
        }
        val currentVersion = old?.version.orEmpty()
        val deviceId = try {
            deviceIdProvider()
        } catch (error: Throwable) {
            lastError = error
            return null
        }
        val registration = try {
            registrar.register(deviceId, currentVersion)
        } catch (error: Throwable) {
            lastError = error
            return null
        }
        if (registration == null) {
            lastError = IllegalStateException("Empty XEAPI key registration response")
            return null
        }
        val publicKey = if (registration.publicKey.isNotEmpty()) {
            registration.publicKey
        } else {
            old?.publicKey.orEmpty()
        }
        val sk = if (!registration.sk.isNullOrEmpty()) registration.sk else old?.sk
        if (publicKey.isEmpty() || sk.isNullOrEmpty()) {
            lastError = IllegalStateException("Incomplete XEAPI key registration response")
            return null
        }
        val merged = XeapiKeyState(
            version = registration.version,
            publicKey = publicKey,
            sk = sk,
        )
        return try {
            store.save(merged)
            lastError = null
            merged
        } catch (error: Throwable) {
            lastError = error
            null
        }
    }

    companion object {
        fun create(
            context: Context,
            deviceIdProvider: () -> String = { NeteaseHttpClient.defaultDeviceId() },
            clock: () -> Long = System::currentTimeMillis,
            random: SecureRandom = SecureRandom(),
            okHttpClient: OkHttpClient = NeteaseHttpClient.defaultOkHttpClient(),
        ): XeapiKeyManager {
            return XeapiKeyManager(
                store = DataStoreXeapiKeyStore(context.applicationContext),
                deviceIdProvider = deviceIdProvider,
                registrar = DefaultXeapiKeyRegistrar(
                    okHttpClient = okHttpClient,
                    clock = clock,
                    random = random,
                ),
            )
        }
    }
}
