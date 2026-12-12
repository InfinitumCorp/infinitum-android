package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Seal must reject salt/nonce/tweak lengths that the matching open() cannot parse.
 * Before the fix a wrong-length salt or GCM nonce produced an envelope that sealed
 * "successfully" but could never be opened again (silent data loss).
 */
class Inf5SealParamsTest {
    private val master = Inf5.randomMaster()
    private val info = "infinitum/test/rec-1"
    private val pt = ByteArray(40) { it.toByte() }

    private fun expectThrow(what: String, block: () -> Any?) {
        try { block(); fail("$what: bad parameter was accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun gcm_rejectsWrongSaltLength() {
        for (n in listOf(0, 16, 31, 33, 64)) {
            expectThrow("gcm salt=$n") { Inf5.sealGcm(master, info, pt, ByteArray(n), ByteArray(Inf5.NONCE_LEN)) }
        }
    }

    @Test fun gcm_rejectsWrongNonceLength() {
        for (n in listOf(1, 8, 11, 13, 16)) {
            expectThrow("gcm nonce=$n") { Inf5.sealGcm(master, info, pt, ByteArray(Inf5.SALT_LEN), ByteArray(n)) }
        }
    }

    @Test fun gcm_correctLengths_roundTrip() {
        val env = Inf5.sealGcm(master, info, pt, ByteArray(Inf5.SALT_LEN) { 7 }, ByteArray(Inf5.NONCE_LEN) { 9 })
        assertArrayEquals(pt, Inf5.openGcm(master, info, env))
    }

    @Test fun codec_seal_rejectsWrongCallerSalt() {
        val c = Inf5Codec.create { master }
        expectThrow("codec salt") { c.seal("notes", "n-1", pt, ByteArray(16), ByteArray(Inf5.NONCE_LEN)) }
        expectThrow("codec nonce") { c.seal("notes", "n-1", pt, ByteArray(Inf5.SALT_LEN), ByteArray(16)) }
    }

    @Test fun xts_rejectsWrongSaltLength() {
        for (n in listOf(0, 16, 31, 33)) {
            expectThrow("xts salt=$n") { Xts.seal(master, info, pt, Xts.tweakFromSector(1), ByteArray(n)) }
        }
    }

    @Test fun xts_rejectsWrongTweakLength() {
        for (n in listOf(0, 8, 15, 17, 32)) {
            expectThrow("xts tweak=$n") { Xts.seal(master, info, pt, ByteArray(n)) }
        }
    }

    @Test fun xts_correctLengths_roundTrip() {
        val env = Xts.seal(master, info, pt, Xts.tweakFromSector(5), ByteArray(Inf5.SALT_LEN) { 3 })
        assertArrayEquals(pt, Xts.open(master, info, env))
    }
}
