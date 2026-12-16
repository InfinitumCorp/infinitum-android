package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * HKDF-SHA-512 must follow RFC 5869 limits. Before the fix, lengths above 255*64
 * wrapped the one-byte block counter to 0 (non-HKDF output, repeating key stream),
 * a negative length threw NegativeArraySizeException, and an empty salt crashed
 * SecretKeySpec instead of using the RFC default of 64 zero bytes.
 */
class Inf5HkdfBoundsTest {
    private val ikm = ByteArray(64) { (it * 7).toByte() }
    private val salt = ByteArray(32) { it.toByte() }

    private fun expectThrow(what: String, block: () -> Any?) {
        try { block(); fail("$what: was accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun maxLengthIsAllowed() {
        val out = Inf5.hkdfSha512(ikm, salt, "info", Inf5.HKDF_MAX_LEN)
        assertEquals(Inf5.HKDF_MAX_LEN, out.size)
    }

    @Test fun overMaxLengthIsRejected() {
        expectThrow("255*64+1") { Inf5.hkdfSha512(ikm, salt, "info", Inf5.HKDF_MAX_LEN + 1) }
    }

    @Test fun negativeLengthIsRejected() {
        expectThrow("-1") { Inf5.hkdfSha512(ikm, salt, "info", -1) }
    }

    @Test fun zeroLengthIsEmpty() {
        assertEquals(0, Inf5.hkdfSha512(ikm, salt, "info", 0).size)
    }

    @Test fun shorterOutputIsPrefixOfLonger() {
        val long = Inf5.hkdfSha512(ikm, salt, "info", 200)
        val short = Inf5.hkdfSha512(ikm, salt, "info", 70)
        assertArrayEquals(long.copyOf(70), short)
    }

    /** Each block is HMAC(PRK, T(i-1) | info | i), checked against the platform HMAC. */
    @Test fun multiBlockOutputFollowsRfc5869() {
        val prk = Inf5.hmacSha512(salt, ikm)
        var t = ByteArray(0)
        var want = ByteArray(0)
        for (i in 1..3) {
            t = Inf5.hmacSha512(prk, t + "info".toByteArray() + byteArrayOf(i.toByte()))
            want += t
        }
        assertArrayEquals(want.copyOf(150), Inf5.hkdfSha512(ikm, salt, "info", 150))
    }

    @Test fun emptySaltMeansHashLenZeros() {
        val a = Inf5.hkdfSha512(ikm, ByteArray(0), "info", 64)
        val b = Inf5.hkdfSha512(ikm, ByteArray(64), "info", 64)
        assertArrayEquals(b, a)
    }
}
