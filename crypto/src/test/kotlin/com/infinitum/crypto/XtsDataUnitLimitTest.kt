package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * IEEE 1619 / SP 800-38E cap one XTS data unit at 2^20 blocks (16 MiB). OpenSSL 3, used by
 * the TypeScript reference, refuses longer units, so before the fix a file sealed here in a
 * single sector above 16 MiB could not be opened by the other implementations.
 */
class XtsDataUnitLimitTest {
    private val master = Inf5.randomMaster()
    private val info = "infinitum/test/file-1"
    private val tweak = Xts.tweakFromSector(3)

    private fun expectThrow(what: String, block: () -> Any?) {
        try { block(); fail("$what: oversized data unit was accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun limitIs16MiB() {
        assertEquals(16 * 1024 * 1024, Xts.MAX_DATA_UNIT)
    }

    @Test fun seal_atLimit_roundTrips() {
        val pt = ByteArray(Xts.MAX_DATA_UNIT) { (it * 31).toByte() }
        val env = Xts.seal(master, info, pt, tweak)
        assertArrayEquals(pt, Xts.open(master, info, env))
    }

    @Test fun seal_rejectsOneByteOverLimit() {
        expectThrow("seal") { Xts.seal(master, info, ByteArray(Xts.MAX_DATA_UNIT + 1), tweak) }
    }

    @Test fun crypt_rejectsOverLimitBothDirections() {
        val key = ByteArray(64) { it.toByte() }
        val big = ByteArray(Xts.MAX_DATA_UNIT + 16)
        expectThrow("encrypt") { Xts.crypt(key, tweak, big, true) }
        expectThrow("decrypt") { Xts.crypt(key, tweak, big, false) }
    }

    @Test fun codec_sealFile_rejectsOverLimit() {
        val c = Inf5Codec.create { master }
        expectThrow("sealFile") { c.sealFile("files", "f-1", 0, ByteArray(Xts.MAX_DATA_UNIT + 1)) }
    }

    @Test fun codec_sealFile_withoutMaster_stillPassesThrough() {
        val c = Inf5Codec.create { null }
        val pt = ByteArray(Xts.MAX_DATA_UNIT + 1)
        assertArrayEquals(pt, c.sealFile("files", "f-1", 0, pt))
    }

    @Test fun codec_openFile_atLimit_roundTrips() {
        val c = Inf5Codec.create { master }
        val pt = ByteArray(Xts.MAX_DATA_UNIT) { (it * 7).toByte() }
        assertArrayEquals(pt, c.openFile("files", "f-1", 0, c.sealFile("files", "f-1", 0, pt)))
    }

    @Test fun codec_openFile_rejectsOversizedEnvelopeBeforeAuthenticating() {
        val c = Inf5Codec.create { master }
        // A well-formed header and matching tweak, one byte longer than sealFile can produce.
        val overhead = Inf5.HEADER_LEN + Inf5.SALT_LEN + Inf5.TWEAK_LEN + Inf5.MAC_LEN
        val env = c.sealFile("files", "f-1", 0, ByteArray(16)).copyOf(overhead + Xts.MAX_DATA_UNIT + 1)
        try {
            c.openFile("files", "f-1", 0, env)
            fail("oversized envelope was accepted")
        } catch (e: Inf5Exception) {
            assertEquals("file envelope too large", e.message)
        }
    }
}
