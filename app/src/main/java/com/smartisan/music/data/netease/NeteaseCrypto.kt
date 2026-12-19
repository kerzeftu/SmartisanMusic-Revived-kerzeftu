package com.smartisan.music.data.netease

import com.smartisan.music.data.netease.crypto.XeapiCrypto
import com.smartisan.music.data.netease.crypto.XeapiEncryptedRequest
import com.smartisan.music.data.netease.crypto.XeapiKeyState
import org.json.JSONObject
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Request-body encryption recovered from the reference APK
 * (`p000.C0932x9`, `p000.yb3`). Field names and constants follow the
 * decompiled implementation; see
 * `.harness/runs/run-20261219-netease-recovery-v1/T02/apk-auth-evidence.md`.
 */
object NeteaseCrypto {
    const val NONCE = "0CoJUm6Qyw8W8jud"
    const val CBC_IV = "0102030405060708"
    const val EAPI_KEY = "e82ckenh8dichen8"
    const val XEAPI_KEY = "rpaWUfe92PZ4WjM9"
    const val RSA_EXPONENT = "010001"
    const val RSA_MODULUS = "e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"

    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    data class WeapiResult(val params: String, val encSecKey: String)

    data class EapiResult(val apiPath: String, val params: String)

    data class EapiHeader(
        val osVersion: String,
        val deviceId: String,
        val mobileName: String,
        val buildVer: String,
        val requestId: String,
        val os: String = "android",
        val appVersion: String = "9.0.90",
        val versionCode: String = "140",
        val resolution: String = "1920x1080",
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("osver", osVersion)
            .put("deviceId", deviceId)
            .put("os", os)
            .put("appver", appVersion)
            .put("versioncode", versionCode)
            .put("mobilename", mobileName)
            .put("buildver", buildVer)
            .put("resolution", resolution)
            .put("requestId", requestId)
    }

    fun randomKey(random: SecureRandom = SecureRandom()): String {
        val builder = StringBuilder(16)
        repeat(16) { builder.append(BASE62[random.nextInt(BASE62.length)]) }
        return builder.toString()
    }

    fun aesCbcBase64(data: String, key: String, iv: String = CBC_IV): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(data.toByteArray(Charsets.UTF_8)))
    }

    fun aesEcbHex(data: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
        return cipher.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }

    fun aesEcbUpperHex(data: String, key: String): String = aesEcbHex(data, key).uppercase(Locale.ROOT)

    fun rsaEncryptHex(key: String): String {
        require(key.isNotEmpty()) { "RSA key must not be empty" }
        val reversed = key.reversed().toByteArray(Charsets.UTF_8)
        val encrypted = BigInteger(1, reversed).modPow(
            BigInteger(RSA_EXPONENT, 16),
            BigInteger(RSA_MODULUS, 16),
        )
        return encrypted.toString(16).padStart(256, '0')
    }

    fun md5Hex(data: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(data.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }

    /**
     * WEAPI: `csrf_token` and `e_r=false` are inserted into the JSON before the
     * two AES-CBC passes; only `params` and `encSecKey` are submitted.
     */
    fun weapiEncrypt(
        jsonBody: String,
        csrfToken: String,
        randomKey: String = randomKey(),
    ): WeapiResult {
        val body = parseObjectOrEmpty(jsonBody)
        body.put("csrf_token", csrfToken)
        body.put("e_r", false)
        val plain = body.toString()
        val params = aesCbcBase64(aesCbcBase64(plain, NONCE), randomKey)
        return WeapiResult(params = params, encSecKey = rsaEncryptHex(randomKey))
    }

    /**
     * EAPI path rewrite from the APK: take the path from the first `/eapi/`
     * occurrence and replace the first `/eapi/` with `/api/`.
     */
    fun eapiApiPath(path: String): String {
        val index = path.indexOf("/eapi/")
        val tail = if (index >= 0) path.substring(index) else path
        return tail.replaceFirst("/eapi/", "/api/")
    }

    fun eapiEncrypt(
        path: String,
        jsonBody: String,
        header: EapiHeader,
    ): EapiResult {
        val apiPath = eapiApiPath(path)
        val body = parseObjectOrEmpty(jsonBody)
        body.put("header", header.toJson())
        body.put("e_r", false)
        val plain = body.toString()
        val md5 = md5Hex("nobody" + apiPath + "use" + plain + "md5forencrypt")
        val message = apiPath + "-36cd479b6b5-" + plain + "-36cd479b6b5-" + md5
        return EapiResult(apiPath = apiPath, params = aesEcbUpperHex(message, EAPI_KEY))
    }

    fun xeapiEncrypt(jsonBody: String): String {
        return aesEcbUpperHex(jsonBody, XEAPI_KEY)
    }

    /**
     * XEAPI v2 request encryption: `B` (body, XOR + fixed key),
     * `S` (X25519 + HKDF + AES-GCM envelope) and `R` (key version).
     * See `XeapiCrypto` for the recovered `p000.yb3` / `p000.xz5` algorithm.
     */
    fun xeapiEncrypt(
        jsonBody: String,
        key: XeapiKeyState,
        random: SecureRandom = SecureRandom(),
    ): XeapiEncryptedRequest {
        return XeapiCrypto.encrypt(jsonBody, key, random)
    }

    private fun parseObjectOrEmpty(jsonBody: String): JSONObject {
        return try {
            if (jsonBody.isBlank()) JSONObject() else JSONObject(jsonBody)
        } catch (_: Throwable) {
            JSONObject()
        }
    }
}
