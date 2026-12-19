package com.smartisan.music.data.netease.crypto

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

class XeapiCryptoTest {

    private fun hex(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private val fixedKey: ByteArray = XeapiCrypto.hexToBytes(XeapiCrypto.AES_KEY_HEX)

    @Test
    fun encodeFieldsUrlEncodesJsonAndBuildsInnerPayload() {
        val encoded = XeapiCrypto.encodeFields("""{"id":123,"q":"a b&c=d"}""")
        val fields = String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        assertTrue(fields == "id=123&q=a+b%26c%3Dd" || fields == "q=a+b%26c%3Dd&id=123")

        assertEquals(
            """{"body":"${Base64.getEncoder().encodeToString("id=123".toByteArray())}","queryString":"e_r=true"}""",
            XeapiCrypto.buildInnerPayload("""{"id":123}"""),
        )
    }

    @Test
    fun encryptWithEphemeralRoundTripsBAndSAndR() {
        val serverPrivate = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val serverPublic = X25519.publicKey(serverPrivate)
        val clientPrivate = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val ephemeral = X25519.KeyPair(privateKey = clientPrivate, publicKey = X25519.publicKey(clientPrivate))
        val encKey = ByteArray(16) { (it + 1).toByte() }
        val xorKey = ByteArray(16) { (it * 7 + 3).toByte() }
        val iv = ByteArray(12) { (it + 10).toByte() }
        val key = XeapiKeyState(
            version = "7",
            publicKey = Base64.getEncoder().encodeToString(serverPublic),
            sk = "secret-sk",
        )
        val body = """{"id":123}"""

        val request = XeapiCrypto.encryptWithEphemeral(body, key, ephemeral, encKey, xorKey, iv)

        // B = Base64(AES-ECB(encKey, xorKey || rotate(Base64(inner XOR xorKey), offset)))
        val bBlock = XeapiCrypto.aesEcbDecrypt(Base64.getDecoder().decode(request.B), encKey)
        assertArrayEquals(xorKey, bBlock.copyOfRange(0, 16))
        val rotated = bBlock.copyOfRange(16, bBlock.size)
        val offset = (xorKey[0].toInt() and 0x0f) % rotated.size
        val unrotated = if (offset == 0) {
            rotated
        } else {
            rotated.copyOfRange(rotated.size - offset, rotated.size) + rotated.copyOfRange(0, rotated.size - offset)
        }
        val xored = Base64.getDecoder().decode(unrotated)
        val innerCipher = ByteArray(xored.size) { index ->
            (xored[index].toInt() xor xorKey[index and 0x0f].toInt()).toByte()
        }
        val innerJson = JSONObject(String(XeapiCrypto.aesEcbDecrypt(innerCipher, fixedKey), Charsets.UTF_8))
        assertEquals("e_r=true", innerJson.getString("queryString"))
        assertEquals(
            "id=123",
            String(Base64.getDecoder().decode(innerJson.getString("body")), Charsets.UTF_8),
        )

        // S = Base64(clientPub || iv || AES-GCM(derivedKey, Base64(encKey)|android|sk))
        val sBytes = Base64.getDecoder().decode(request.S)
        assertArrayEquals(ephemeral.publicKey, sBytes.copyOfRange(0, 32))
        assertArrayEquals(iv, sBytes.copyOfRange(32, 44))
        val shared = X25519.sharedSecret(serverPrivate, ephemeral.publicKey)
        val derived = XeapiCrypto.hkdf(shared, ephemeral.publicKey)
        val plain = XeapiCrypto.aesGcmDecrypt(sBytes.copyOfRange(44, sBytes.size), derived, iv)
        assertEquals(
            Base64.getEncoder().encodeToString(encKey) + "|android|secret-sk",
            String(plain, Charsets.UTF_8),
        )

        // R = Base64(AES-ECB(fixedKey, version + "|"))
        assertEquals(
            "7|",
            String(
                XeapiCrypto.aesEcbDecrypt(Base64.getDecoder().decode(request.R), fixedKey),
                Charsets.UTF_8,
            ),
        )
    }

    @Test
    fun encryptProducesRandomizedBase64Fields() {
        val serverPrivate = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val key = XeapiKeyState(
            version = "v1",
            publicKey = Base64.getEncoder().encodeToString(X25519.publicKey(serverPrivate)),
            sk = "sk-1",
        )

        val first = XeapiCrypto.encrypt("""{"a":1}""", key)
        val second = XeapiCrypto.encrypt("""{"a":1}""", key)

        assertTrue(first.B.isNotEmpty() && first.S.isNotEmpty() && first.R.isNotEmpty())
        assertTrue(first.B != second.B)
        assertTrue(first.S != second.S)
        assertEquals(first.R, second.R)
        assertEquals(
            "v1|",
            String(XeapiCrypto.aesEcbDecrypt(Base64.getDecoder().decode(first.R), fixedKey), Charsets.UTF_8),
        )
    }

    @Test
    fun decryptKeyResponseHandlesPlainAndGzipPayloads() {
        val publicKey = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
        val plainJson = """{"version":"v3","publicKey":"$publicKey","sk":"sk-3"}"""
        val plainEncrypted = Base64.getEncoder().encodeToString(
            XeapiCrypto.aesEcbEncrypt(plainJson.toByteArray(Charsets.UTF_8), fixedKey),
        )

        val plain = XeapiCrypto.decryptKeyResponse(plainEncrypted)
        assertEquals("v3", plain.version)
        assertEquals(publicKey, plain.publicKey)
        assertEquals("sk-3", plain.sk)

        val gzipBytes = ByteArrayOutputStream().also { output ->
            GZIPOutputStream(output).use { gzip ->
                gzip.write(plainJson.toByteArray(Charsets.UTF_8))
            }
        }.toByteArray()
        val gzipEncrypted = Base64.getEncoder().encodeToString(
            XeapiCrypto.aesEcbEncrypt(gzipBytes, fixedKey),
        )
        val gzip = XeapiCrypto.decryptKeyResponse(gzipEncrypted)
        assertEquals("v3", gzip.version)
        assertEquals(publicKey, gzip.publicKey)
        assertEquals("sk-3", gzip.sk)
    }

    @Test
    fun decryptKeyResponseKeepsMissingSkNull() {
        val plainJson = """{"version":"v4","publicKey":"pub","sk":null}"""
        val encrypted = Base64.getEncoder().encodeToString(
            XeapiCrypto.aesEcbEncrypt(plainJson.toByteArray(Charsets.UTF_8), fixedKey),
        )

        val result = XeapiCrypto.decryptKeyResponse(encrypted)

        assertEquals("v4", result.version)
        assertEquals("pub", result.publicKey)
        assertNull(result.sk)
    }
}
