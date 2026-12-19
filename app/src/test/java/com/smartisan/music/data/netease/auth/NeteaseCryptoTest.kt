package com.smartisan.music.data.netease.auth

import com.smartisan.music.data.netease.NeteaseCrypto
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class NeteaseCryptoTest {

    private fun decryptCbcBase64(value: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key.toByteArray(), "AES"),
            IvParameterSpec(NeteaseCrypto.CBC_IV.toByteArray()),
        )
        return String(cipher.doFinal(Base64.getDecoder().decode(value)))
    }

    private fun decryptEcbHex(value: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"))
        val bytes = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return String(cipher.doFinal(bytes))
    }

    @Test
    fun weapiEncryptRoundTripsAndInjectsCsrfAndEr() {
        val result = NeteaseCrypto.weapiEncrypt(
            jsonBody = """{"type":1}""",
            csrfToken = "token-abc",
            randomKey = "abcdefghijklmnop",
        )

        val once = decryptCbcBase64(result.params, "abcdefghijklmnop")
        val plain = decryptCbcBase64(once, NeteaseCrypto.NONCE)
        val json = JSONObject(plain)
        assertEquals(1, json.getInt("type"))
        assertEquals("token-abc", json.getString("csrf_token"))
        assertFalse(json.getBoolean("e_r"))
        assertEquals(256, result.encSecKey.length)
        assertTrue(result.encSecKey.all { it in "0123456789abcdef" })
    }

    @Test
    fun eapiEncryptMatchesRecoveredMessageFormat() {
        val header = NeteaseCrypto.EapiHeader(
            osVersion = "14",
            deviceId = "device-1",
            mobileName = "Pixel 8",
            buildVer = "1700000000",
            requestId = "1700000000000_4321",
        )
        val result = NeteaseCrypto.eapiEncrypt(
            path = "/eapi/nuser/account/get",
            jsonBody = "{}",
            header = header,
        )

        assertEquals("/api/nuser/account/get", result.apiPath)
        assertTrue(result.params.all { it in "0123456789ABCDEF" })
        val message = decryptEcbHex(result.params, NeteaseCrypto.EAPI_KEY)
        val parts = message.split("-36cd479b6b5-")
        assertEquals(3, parts.size)
        assertEquals("/api/nuser/account/get", parts[0])
        val body = JSONObject(parts[1])
        assertFalse(body.getBoolean("e_r"))
        val sentHeader = body.getJSONObject("header")
        assertEquals("android", sentHeader.getString("os"))
        assertEquals("9.0.90", sentHeader.getString("appver"))
        assertEquals("140", sentHeader.getString("versioncode"))
        assertEquals("1920x1080", sentHeader.getString("resolution"))
        assertEquals("device-1", sentHeader.getString("deviceId"))
        assertEquals("14", sentHeader.getString("osver"))
        assertEquals("Pixel 8", sentHeader.getString("mobilename"))
        assertEquals("1700000000", sentHeader.getString("buildver"))
        assertEquals("1700000000000_4321", sentHeader.getString("requestId"))
        val expectedMd5 = NeteaseCrypto.md5Hex(
            "nobody/api/nuser/account/getuse" + parts[1] + "md5forencrypt",
        )
        assertEquals(expectedMd5, parts[2])
    }

    @Test
    fun xeapiEncryptIsUpperCaseAesEcbHex() {
        val body = """{"path":"/api/v1/search","data":{}}"""
        val encrypted = NeteaseCrypto.xeapiEncrypt(body)

        assertTrue(encrypted.all { it in "0123456789ABCDEF" })
        assertEquals(body, decryptEcbHex(encrypted, NeteaseCrypto.XEAPI_KEY))
    }

    @Test
    fun md5AndRandomKeyHaveExpectedShape() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", NeteaseCrypto.md5Hex("abc"))
        val key = NeteaseCrypto.randomKey()
        assertEquals(16, key.length)
        assertTrue(key.all { it.isLetterOrDigit() })
    }
}
