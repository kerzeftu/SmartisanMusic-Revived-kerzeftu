package com.smartisan.music.data.netease

import com.smartisan.music.data.netease.crypto.XeapiKeyManager
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random

/**
 * Response of a Netease API request.
 *
 * Logical API errors (for example `code=-460` or a non-2xx HTTP status whose
 * body is still JSON) are returned normally with [code] taken from the JSON
 * `code` field (falling back to the HTTP status). Only transport failures,
 * empty bodies and non-JSON bodies throw [IOException].
 */
data class NeteaseResponse(
    val code: Int,
    val body: JSONObject,
    val headers: Headers,
    val httpCode: Int,
) {
    fun setCookieHeaders(): List<String> = headers.values("Set-Cookie")
}

/**
 * HTTP client recovered from the APK's `ec3` / `bc3` / `yb3` stack:
 * JSON POST against Netease hosts with Cookie/User-Agent rewriting and
 * WEAPI/EAPI/XEAPI body encryption. Set-Cookie is *not* persisted
 * automatically; the auth repository merges and saves cookies explicitly.
 */
class NeteaseHttpClient(
    private val cookieProvider: suspend () -> String,
    private val realIpProvider: suspend () -> String? = { null },
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val eapiBaseUrl: String = EAPI_BASE_URL,
    private val xeapiBaseUrl: String = XEAPI_BASE_URL,
    private val osVersion: String = androidOsVersion(),
    private val deviceModel: String = androidDeviceModel(),
    private val deviceIdProvider: () -> String = { defaultDeviceId() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val requestIdSuffixGenerator: () -> Int = { Random.nextInt(1000, 10000) },
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val xeapiKeyManager: XeapiKeyManager? = null,
) : Closeable {

    /**
     * Last failure encountered while obtaining the XEAPI key pair. Non-null
     * means XEAPI requests have fallen back to the legacy `eparams` body and
     * the network call may fail; callers/UI can surface this state.
     */
    @Volatile
    var lastXeapiKeyFailure: Throwable? = null
        private set

    suspend fun post(path: String, body: JSONObject = JSONObject()): NeteaseResponse {
        require(path.isNotBlank()) { "path must not be blank" }
        val storedCookies = cookieProvider().takeIf { it.isNotBlank() }
        val now = clock()
        val deviceId = deviceIdProvider()
        val url = resolveUrl(path)
        val headers = NeteaseRequestHeaders.build(
            path = path,
            storedCookies = storedCookies,
            deviceId = deviceId,
            osVersion = osVersion,
            deviceModel = deviceModel,
            nowMillis = now,
        )
        val jsonBody = body.toString()
        val mode = cipherModeForPath(path)

        val builder = Request.Builder().url(url)
        val requestBody = when (mode) {
            NeteaseCipherMode.WEAPI -> {
                val encrypted = NeteaseCrypto.weapiEncrypt(
                    jsonBody = jsonBody,
                    csrfToken = NeteaseRequestHeaders.extractCsrf(headers.cookie),
                )
                FormBody.Builder()
                    .add("params", encrypted.params)
                    .add("encSecKey", encrypted.encSecKey)
                    .build()
            }

            NeteaseCipherMode.EAPI -> {
                val header = NeteaseCrypto.EapiHeader(
                    osVersion = osVersion,
                    deviceId = deviceId,
                    mobileName = deviceModel,
                    buildVer = now.toString().take(10),
                    requestId = now.toString() + "_" + requestIdSuffixGenerator(),
                )
                val encrypted = NeteaseCrypto.eapiEncrypt(path = path, jsonBody = jsonBody, header = header)
                FormBody.Builder()
                    .add("params", encrypted.params)
                    .build()
            }

            NeteaseCipherMode.XEAPI -> {
                val keyManager = xeapiKeyManager
                val key = keyManager?.getOrRegister()
                if (key != null) {
                    val encrypted = NeteaseCrypto.xeapiEncrypt(jsonBody, key)
                    lastXeapiKeyFailure = null
                    FormBody.Builder()
                        .add("B", encrypted.B)
                        .add("S", encrypted.S)
                        .add("R", encrypted.R)
                        .build()
                } else {
                    if (keyManager != null) {
                        lastXeapiKeyFailure = keyManager.lastError
                            ?: IllegalStateException("XEAPI key registration returned no key")
                    }
                    // APK `yb3` falls back to the fixed-key `eparams` body when
                    // the security key pair is unavailable.
                    val encrypted = NeteaseCrypto.xeapiEncrypt(jsonBody)
                    FormBody.Builder()
                        .add("eparams", encrypted)
                        .build()
                }
            }

            NeteaseCipherMode.PLAIN -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)

            NeteaseCipherMode.LINUXAPI -> {
                throw UnsupportedOperationException("LINUXAPI request encryption is not implemented")
            }
        }
        builder.post(requestBody)
        builder.header("User-Agent", headers.userAgent)
        builder.header("Cookie", headers.cookie)
        headers.referer?.let { builder.header("Referer", it) }
        headers.extraHeaders.forEach { (name, value) -> builder.header(name, value) }

        if (!path.contains("/login/qrcode/") && url.host.contains("163.com", ignoreCase = true)) {
            val realIp = realIpProvider()?.trim()
            if (!realIp.isNullOrEmpty()) {
                builder.header("X-Real-IP", realIp)
                builder.header("X-Forwarded-For", realIp)
            }
        }

        val raw = execute(builder.build())
        if (raw.bodyText.isBlank()) {
            throw IOException("Empty response body from " + path + " (HTTP " + raw.httpCode + ")")
        }
        val json = try {
            JSONObject(raw.bodyText)
        } catch (error: JSONException) {
            throw IOException("Invalid JSON response from " + path + " (HTTP " + raw.httpCode + ")", error)
        }
        val code = if (json.has("code")) json.optInt("code", raw.httpCode) else raw.httpCode
        return NeteaseResponse(code = code, body = json, headers = raw.headers, httpCode = raw.httpCode)
    }

    override fun close() {
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        okHttpClient.cache?.close()
    }

    private fun resolveUrl(path: String): HttpUrl {
        val rawUrl = if (path.startsWith("http://") || path.startsWith("https://")) {
            path
        } else {
            val base = when (cipherModeForPath(path)) {
                NeteaseCipherMode.EAPI -> eapiBaseUrl
                NeteaseCipherMode.XEAPI -> xeapiBaseUrl
                else -> baseUrl
            }
            base.trimEnd('/') + "/" + path.trimStart('/')
        }
        return rawUrl.toHttpUrl()
    }

    private suspend fun execute(request: Request): RawResponse {
        return suspendCancellableCoroutine { continuation ->
            val call = okHttpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            try {
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use {
                                val text = it.body?.string().orEmpty()
                                if (continuation.isActive) {
                                    continuation.resume(
                                        RawResponse(
                                            httpCode = it.code,
                                            headers = it.headers,
                                            bodyText = text,
                                        ),
                                    )
                                }
                            }
                        } catch (error: Throwable) {
                            if (continuation.isActive) continuation.resumeWithException(error)
                        }
                    }
                })
            } catch (error: Throwable) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
    }

    private data class RawResponse(
        val httpCode: Int,
        val headers: Headers,
        val bodyText: String,
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://music.163.com"
        const val EAPI_BASE_URL = "https://interface.music.163.com"
        const val XEAPI_BASE_URL = "https://interface3.music.163.com"

        internal const val WEB_OS_SUFFIX =
            "os=pc; osver=Microsoft-Windows-10-Professional-build-10512-64bit; appver=3.0.1.201552"
        internal const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        internal const val WEB_REFERER = "https://music.163.com"
        internal const val EAPI_APP_VERSION = "9.0.90"
        internal const val XEAPI_APP_VERSION = "9.5.61"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        private fun androidOsVersion(): String = runCatching { android.os.Build.VERSION.RELEASE }.getOrNull() ?: "14"

        private fun androidDeviceModel(): String = runCatching { android.os.Build.MODEL }.getOrNull() ?: "Android"

        /**
         * APK `zb3`: `md5(BUILD.BRAND + "_" + BUILD.MODEL + "_" + BUILD.BOARD)`.
         */
        fun defaultDeviceId(): String {
            val brand = runCatching { android.os.Build.BRAND }.getOrNull().orEmpty()
            val model = runCatching { android.os.Build.MODEL }.getOrNull().orEmpty()
            val board = runCatching { android.os.Build.BOARD }.getOrNull().orEmpty()
            return computeDeviceId(brand, model, board)
        }

        fun computeDeviceId(brand: String, model: String, board: String): String {
            return NeteaseCrypto.md5Hex(brand + "_" + model + "_" + board)
        }
    }
}

/**
 * Real-IP spoofing headers recovered from `bc3`:
 * when enabled, a valid custom IPv4 is used, otherwise the APK falls back to a
 * random `prefix.(1..254).(1..254)` address from a fixed prefix list (the
 * fallback is generated once per process, mirroring the APK's lazy value).
 */
object NeteaseRealIp {
    private val IPV4 = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
    private val PREFIXES = listOf(
        "116.25", "218.17", "113.88", "121.14", "119.137",
        "58.60", "124.127", "223.73", "116.228", "180.168",
    )

    private val fallbackIp: String by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        randomDefaultIp(Random.Default)
    }

    fun isValidIpv4(value: String): Boolean = IPV4.matches(value)

    fun resolve(useRealIp: Boolean, customRealIp: String): String? {
        if (!useRealIp) return null
        val custom = customRealIp.trim()
        return if (isValidIpv4(custom)) custom else fallbackIp
    }

    internal fun randomDefaultIp(random: Random): String {
        val prefix = PREFIXES[random.nextInt(PREFIXES.size)]
        val third = random.nextInt(1, 255)
        val fourth = random.nextInt(1, 255)
        return "$prefix.$third.$fourth"
    }
}

internal enum class NeteaseCipherMode { WEAPI, EAPI, XEAPI, PLAIN, LINUXAPI }

internal fun cipherModeForPath(path: String): NeteaseCipherMode {
    return when {
        path.contains("/linux/api/") -> NeteaseCipherMode.LINUXAPI
        path.contains("/eapi/") -> NeteaseCipherMode.EAPI
        path.contains("/xeapi/") -> NeteaseCipherMode.XEAPI
        path.contains("/weapi/") || path.contains("/api/") -> NeteaseCipherMode.WEAPI
        else -> NeteaseCipherMode.PLAIN
    }
}

internal data class NeteaseRequestHeaders(
    val userAgent: String,
    val cookie: String,
    val referer: String?,
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    companion object {
        fun build(
            path: String,
            storedCookies: String?,
            deviceId: String,
            osVersion: String,
            deviceModel: String,
            nowMillis: Long,
        ): NeteaseRequestHeaders {
            return when {
                path.contains("/eapi/") -> NeteaseRequestHeaders(
                    userAgent = "NeteaseMusic/${NeteaseHttpClient.EAPI_APP_VERSION} (Linux; U; Android $osVersion; zh_CN; $deviceModel)",
                    cookie = eapiCookie(storedCookies, path, osVersion),
                    referer = null,
                )

                path.contains("/xeapi/") -> {
                    val buildVer = nowMillis.toString().take(10)
                    val extra = linkedMapOf(
                        "X-Client-Enc-State" to "ENCRYPTED",
                        "x-aeapi" to "true",
                        "content-type" to "application/x-www-form-urlencoded;charset=utf-8",
                        "x-deviceid" to deviceId,
                        "x-os" to "android",
                        "x-osver" to osVersion,
                        "x-appver" to NeteaseHttpClient.XEAPI_APP_VERSION,
                        "x-sdeviceid" to deviceId,
                        "x-buildver" to buildVer,
                    )
                    extractMusicU(storedCookies.orEmpty())?.let { extra["x-music-u"] = it }
                    NeteaseRequestHeaders(
                        userAgent = "NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android $osVersion; $deviceModel)",
                        cookie = xeapiCookie(storedCookies, osVersion, deviceId, buildVer),
                        referer = null,
                        extraHeaders = extra,
                    )
                }

                else -> NeteaseRequestHeaders(
                    userAgent = NeteaseHttpClient.WEB_USER_AGENT,
                    cookie = webCookie(storedCookies, path),
                    referer = NeteaseHttpClient.WEB_REFERER,
                )
            }
        }

        /**
         * WEB/WEAPI Cookie: stored cookies are skipped for QR-code requests,
         * then the PC `os=` suffix is appended unless any `os=` is present.
         */
        fun webCookie(storedCookies: String?, path: String): String {
            val base = if (path.contains("/login/qrcode/")) "" else storedCookies.orEmpty()
            return when {
                base.startsWith("os=") -> base
                base.isEmpty() -> NeteaseHttpClient.WEB_OS_SUFFIX
                else -> base + "; " + NeteaseHttpClient.WEB_OS_SUFFIX
            }
        }

        /**
         * EAPI Cookie: drop `os=` entries from stored cookies, then append the
         * Android suffix. `/eapi/feedback/weblog` uses `os=osx` only.
         */
        fun eapiCookie(storedCookies: String?, path: String, osVersion: String): String {
            val parts = storedCookies.orEmpty()
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("os=") }
            val suffix = if (path.contains("/eapi/feedback/weblog")) {
                "os=osx"
            } else {
                "os=android; appver=${NeteaseHttpClient.EAPI_APP_VERSION}; osver=$osVersion"
            }
            val prefix = parts.joinToString("; ")
            return if (prefix.isEmpty()) suffix else prefix + "; " + suffix
        }

        fun xeapiCookie(
            storedCookies: String?,
            osVersion: String,
            deviceId: String,
            buildVer: String,
        ): String {
            val base = "os=android; osver=" + osVersion +
                "; appver=" + NeteaseHttpClient.XEAPI_APP_VERSION +
                "; deviceId=" + deviceId +
                "; sDeviceId=" + deviceId +
                "; buildver=" + buildVer
            return if (storedCookies.isNullOrBlank()) base else base + "; " + storedCookies
        }

        fun extractCsrf(cookieHeader: String): String {
            return Regex("__csrf=([^;]+)").find(cookieHeader)?.groupValues?.getOrNull(1).orEmpty()
        }

        fun extractMusicU(cookieHeader: String): String? {
            val value = Regex("MUSIC_U=([^;]+)").find(cookieHeader)?.groupValues?.getOrNull(1)
            return value?.takeIf { it.isNotEmpty() }
        }
    }
}
