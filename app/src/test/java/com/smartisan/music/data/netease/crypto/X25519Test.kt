package com.smartisan.music.data.netease.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class X25519Test {

    private fun hex(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun rfc7748KeyAgreementVector() {
        val alicePrivate = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val alicePublic = hex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        val bobPrivate = hex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        val bobPublic = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val shared = hex("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")

        assertArrayEquals(alicePublic, X25519.publicKey(alicePrivate))
        assertArrayEquals(bobPublic, X25519.publicKey(bobPrivate))
        assertArrayEquals(shared, X25519.sharedSecret(alicePrivate, bobPublic))
        assertArrayEquals(shared, X25519.sharedSecret(bobPrivate, alicePublic))
    }

    @Test
    fun rfc7748ScalarMultiplicationVector() {
        val scalar = hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4")
        val u = hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
        val expected = "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552"

        assertArrayEquals(hex(expected), X25519.sharedSecret(scalar, u))
    }

    @Test
    fun highBitOfPeerUCoordinateIsMasked() {
        val alicePrivate = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val bobPublic = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val masked = bobPublic.copyOf().also { it[31] = (it[31].toInt() or 0x80).toByte() }

        val expected = X25519.sharedSecret(alicePrivate, bobPublic)
        assertArrayEquals(expected, X25519.sharedSecret(alicePrivate, masked))
        assertArrayEquals(
            hex("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742"),
            expected,
        )
        check(bytesToHex(expected).startsWith("4a5d"))
    }
}
