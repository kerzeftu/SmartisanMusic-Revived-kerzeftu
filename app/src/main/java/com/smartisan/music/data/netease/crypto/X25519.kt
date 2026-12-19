package com.smartisan.music.data.netease.crypto

import java.math.BigInteger
import java.security.SecureRandom

/**
 * RFC 7748 X25519 implementation.
 *
 * The reference APK uses BouncyCastle's X25519 provider (`p000.xz5`, `p000.yb3`),
 * but the project does not ship BouncyCastle and `minSdk` is 27 where the
 * platform X25519 provider is not guaranteed. This pure Kotlin Montgomery
 * ladder reproduces the same raw 32-byte key agreement (little-endian scalars
 * and u-coordinates, high bit of the u-coordinate masked, standard clamping).
 */
object X25519 {
    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24: BigInteger = BigInteger.valueOf(121665)
    private val TWO = BigInteger.valueOf(2)
    private val BASE_POINT: ByteArray = ByteArray(32).also { it[0] = 9 }

    class KeyPair(
        val privateKey: ByteArray,
        val publicKey: ByteArray,
    )

    fun generateKeyPair(random: SecureRandom = SecureRandom()): KeyPair {
        val raw = ByteArray(32)
        random.nextBytes(raw)
        val privateKey = clamp(raw)
        return KeyPair(privateKey = privateKey, publicKey = scalarMult(privateKey, BASE_POINT))
    }

    fun publicKey(privateKey: ByteArray): ByteArray {
        require(privateKey.size == 32) { "X25519 private key must be 32 bytes" }
        return scalarMult(privateKey, BASE_POINT)
    }

    fun sharedSecret(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        require(privateKey.size == 32) { "X25519 private key must be 32 bytes" }
        require(publicKey.size == 32) { "X25519 public key must be 32 bytes" }
        return scalarMult(privateKey, publicKey)
    }

    private fun scalarMult(scalar: ByteArray, uCoordinate: ByteArray): ByteArray {
        val k = clamp(scalar)
        val u = uCoordinate.copyOf()
        u[31] = (u[31].toInt() and 0x7f).toByte()
        val x1 = decodeLittleEndian(u)

        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = 0

        for (t in 254 downTo 0) {
            val kt = (k[t ushr 3].toInt() ushr (t and 7)) and 1
            swap = swap xor kt
            if (swap != 0) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = kt

            val a = (x2 + z2).mod(P)
            val aa = (a * a).mod(P)
            val b = (x2 - z2).mod(P)
            val bb = (b * b).mod(P)
            val e = (aa - bb).mod(P)
            val c = (x3 + z3).mod(P)
            val d = (x3 - z3).mod(P)
            val da = (d * a).mod(P)
            val cb = (c * b).mod(P)
            x3 = (da + cb).pow(2).mod(P)
            z3 = (x1 * (da - cb).pow(2)).mod(P)
            x2 = (aa * bb).mod(P)
            z2 = (e * (aa + A24 * e)).mod(P)
        }

        if (swap != 0) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }
        val result = (x2 * z2.modPow(P.subtract(TWO), P)).mod(P)
        return encodeLittleEndian(result)
    }

    private fun clamp(scalar: ByteArray): ByteArray {
        require(scalar.size == 32) { "X25519 scalar must be 32 bytes" }
        val k = scalar.copyOf()
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()
        return k
    }

    private fun decodeLittleEndian(bytes: ByteArray): BigInteger {
        val bigEndian = ByteArray(bytes.size) { index -> bytes[bytes.size - 1 - index] }
        return BigInteger(1, bigEndian).mod(P)
    }

    private fun encodeLittleEndian(value: BigInteger): ByteArray {
        val bigEndian = value.toByteArray()
        val out = ByteArray(32)
        val length = minOf(bigEndian.size, 32)
        for (i in 0 until length) {
            out[i] = bigEndian[bigEndian.size - 1 - i]
        }
        return out
    }
}
