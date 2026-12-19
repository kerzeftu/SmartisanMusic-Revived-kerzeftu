package com.smartisan.music.data.netease.crypto

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * XEAPI request encryption recovered from the reference APK 0.4.0
 * (`p000.yb3`, `p000.xz5`, `p000.bm`; evidence:
 * `.harness/runs/run-20261219-netease-recovery-v1/T03/dex_dump.txt`,
 * `yb3` XEAPI branch lines 4015145-4015500, `xz5` lines 3975234-3975450).
 *
 * Flow:
 * 1. JSON body is flattened to `key=value&...` with URL-encoded entries and
 *    base64-encoded; the inner JSON `{"body":"<fields>","queryString":"e_r=true"}`
 *    is AES-ECB encrypted with the fixed key [AES_KEY_HEX].
 * 2. A random 16-byte `encKey`, 16-byte `xorKey` and 12-byte GCM IV are drawn.
 *    The encrypted inner payload is XORed with `xorKey` (index & 0x0f), base64
 *    encoded, rotated by `(xorKey[0] & 0x0f) % length`, prefixed with
 *    `xorKey`, AES-ECB encrypted with `encKey` and base64 encoded -> `B`.
 * 3. A fresh X25519 key pair is generated against the registered server
 *    public key; HKDF-SHA256 (salt = 32 zero bytes, info = client public key
 *    || 0x01) yields a 16-byte AES-GCM key.
 * 4. `Base64(encKey)|android|<sk>` is AES-GCM encrypted with that key; `S` is
 *    `Base64(clientPublicKey || iv || ciphertext)`.
 * 5. `R` is `Base64(AES-ECB(fixedKey, version + "|"))`.
 */
object XeapiCrypto {
    const val AES_KEY_HEX = "ab1d5a430f6bb04a3f01e81ddd72bd916d5ce591248ac128714806d7f8fb1b84"
    const val PLATFORM = "android"
    const val QUERY_STRING = "e_r=true"

    private val FIXED_KEY: ByteArray by lazy { hexToBytes(AES_KEY_HEX) }

    fun encodeFields(jsonBody: String): String {
        val fields = LinkedHashMap<String, String>()
        try {
            val json = if (jsonBody.isBlank()) JSONObject() else JSONObject(jsonBody)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                fields[key] = json.get(key).toString()
            }
        } catch (_: Throwable) {
            fields.clear()
        }
        val encoded = fields.entries.joinToString("&") { (key, value) ->
            URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }
        return Base64.getEncoder().encodeToString(encoded.toByteArray(Charsets.UTF_8))
    }

    fun buildInnerPayload(jsonBody: String): String {
        val fields = encodeFields(jsonBody)
        return "{\"body\":\"$fields\",\"queryString\":\"$QUERY_STRING\"}"
    }

    fun encrypt(
        jsonBody: String,
        key: XeapiKeyState,
        random: SecureRandom = SecureRandom(),
    ): XeapiEncryptedRequest {
        val ephemeral = X25519.generateKeyPair(random)
        val encKey = ByteArray(16).also(random::nextBytes)
        val xorKey = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        return encryptWithEphemeral(jsonBody, key, ephemeral, encKey, xorKey, iv)
    }

    internal fun encryptWithEphemeral(
        jsonBody: String,
        key: XeapiKeyState,
        ephemeral: X25519.KeyPair,
        encKey: ByteArray,
        xorKey: ByteArray,
        iv: ByteArray,
    ): XeapiEncryptedRequest {
        require(encKey.size == 16) { "encKey must be 16 bytes" }
        require(xorKey.size == 16) { "xorKey must be 16 bytes" }
        require(iv.size == 12) { "iv must be 12 bytes" }
        require(ephemeral.publicKey.size == 32) { "client public key must be 32 bytes" }

        val serverPublicKey = Base64.getDecoder().decode(key.publicKey)
        require(serverPublicKey.size == 32) { "server public key must be 32 bytes" }
        val sharedSecret = X25519.sharedSecret(ephemeral.privateKey, serverPublicKey)
        val derivedKey = hkdf(sharedSecret, ephemeral.publicKey)

        val inner = aesEcbEncrypt(buildInnerPayload(jsonBody).toByteArray(Charsets.UTF_8), FIXED_KEY)
        val xored = ByteArray(inner.size) { index ->
            (inner[index].toInt() xor xorKey[index and 0x0f].toInt()).toByte()
        }
        val rotatedSource = Base64.getEncoder().encodeToString(xored).toByteArray(Charsets.UTF_8)
        val offset = if (rotatedSource.isEmpty()) {
            0
        } else {
            (xorKey[0].toInt() and 0x0f) % rotatedSource.size
        }
        val rotated = rotatedSource.copyOfRange(offset, rotatedSource.size) +
            rotatedSource.copyOfRange(0, offset)
        val blob = xorKey + rotated
        val b = Base64.getEncoder().encodeToString(aesEcbEncrypt(blob, encKey))

        val gcmPlain = (Base64.getEncoder().encodeToString(encKey) + "|" + PLATFORM + "|" + key.sk)
            .toByteArray(Charsets.UTF_8)
        val gcmCipher = Cipher.getInstance("AES/GCM/NoPadding")
        gcmCipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(derivedKey, "AES"),
            GCMParameterSpec(128, iv),
        )
        val gcmEncrypted = gcmCipher.doFinal(gcmPlain)
        val s = Base64.getEncoder().encodeToString(ephemeral.publicKey + iv + gcmEncrypted)
        val r = Base64.getEncoder().encodeToString(
            aesEcbEncrypt((key.version + "|").toByteArray(Charsets.UTF_8), FIXED_KEY),
        )
        return XeapiEncryptedRequest(B = b, S = s, R = r)
    }

    /**
     * HKDF-SHA256 as implemented in `yb3`: PRK = HMAC(32 zero bytes, shared),
     * OKM = HMAC(PRK, clientPublicKey || 0x01), truncated to 16 bytes.
     */
    fun hkdf(sharedSecret: ByteArray, clientPublicKey: ByteArray): ByteArray {
        val prk = hmacSha256(ByteArray(32), sharedSecret)
        val okm = hmacSha256(prk, clientPublicKey + byteArrayOf(1))
        return okm.copyOfRange(0, 16)
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /**
     * Decrypts the registration response `data.encryptedData` with the fixed
     * XEAPI AES key. The APK's `xz5.c` gunzips the AES plaintext when it starts
     * with the GZIP magic bytes before parsing `version`/`publicKey`/`sk`.
     */
    fun decryptKeyResponse(encryptedData: String): XeapiKeyRegistration {
        val decrypted = aesEcbDecrypt(FixedAesCipher.decode(encryptedData), FIXED_KEY)
        val plain = if (decrypted.size >= 2 &&
            decrypted[0] == 0x1f.toByte() &&
            decrypted[1] == 0x8b.toByte()
        ) {
            gunzip(decrypted)
        } else {
            decrypted
        }
        val json = JSONObject(String(plain, Charsets.UTF_8))
        val version = json.optString("version", "")
        val publicKey = json.optString("publicKey", "")
        val sk = if (json.has("sk") && !json.isNull("sk")) json.getString("sk") else null
        return XeapiKeyRegistration(version = version, publicKey = publicKey, sk = sk)
    }

    private object FixedAesCipher {
        fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)
    }

    fun aesEcbEncrypt(data: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun aesEcbDecrypt(data: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun aesCbcEncrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    fun aesGcmDecrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    fun aesGcmEncrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "hex length must be even" }
        return ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    fun hex(value: ByteArray): String {
        val builder = StringBuilder(value.size * 2)
        for (byte in value) {
            builder.append(String.format(Locale.ROOT, "%02x", byte.toInt() and 0xFF))
        }
        return builder.toString()
    }

    private fun gunzip(data: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(data)).use { input ->
            val output = ByteArrayOutputStream()
            input.copyTo(output)
            return output.toByteArray()
        }
    }
}
