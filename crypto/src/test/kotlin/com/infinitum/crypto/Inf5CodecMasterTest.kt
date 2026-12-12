package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

/**
 * Inf5Codec must own its copy of the master. Before the fix it kept the caller's array, so
 * wiping that array after create() (normal key hygiene) silently switched the codec to an
 * all-zero key: new envelopes sealed fine but could never be opened with the real master.
 * A master of the wrong length was also accepted and only failed later on every call.
 */
class Inf5CodecMasterTest {
    private val pt = "hello inf512".toByteArray()

    @Test fun wipingCallerMasterDoesNotChangeCodecKey() {
        val master = Inf512MasterProvider.newMaster()
        val keep = master.copyOf()
        val c = Inf5Codec.create { master }
        master.fill(0)
        val env = c.seal("records", "r-1", pt)!!
        // Must open under the ORIGINAL master, not the wiped one.
        assertArrayEquals(pt, Inf5.openGcm(keep, Inf5.info(Inf5Codec.PRODUCT, "records", "r-1"), env))
        assertArrayEquals(pt, c.open("records", "r-1", env))
    }

    @Test fun wipingCallerMasterDoesNotBreakFileEnvelopes() {
        val master = Inf512MasterProvider.newMaster()
        val keep = master.copyOf()
        val c = Inf5Codec.create { master }
        master.fill(0)
        val data = ByteArray(48) { it.toByte() }
        val env = c.sealFile("files", "f-1", 2, data)
        assertArrayEquals(data, Inf5Codec.create { keep }.openFile("files", "f-1", 2, env))
    }

    @Test fun shortMasterIsRejectedAtCreate() {
        try { Inf5Codec.create { ByteArray(32) }; fail("32-byte master accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun longMasterIsRejectedAtCreate() {
        try { Inf5Codec.create { ByteArray(65) { 1 } }; fail("65-byte master accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun emptyMasterIsRejectedNotTreatedAsPlaintextFallback() {
        try { Inf5Codec.create { ByteArray(0) }; fail("empty master accepted") } catch (_: Inf5Exception) { }
    }

    @Test fun nullMasterStillFallsBackToPlaintext() {
        val c = Inf5Codec.create { null }
        assertFalse(c.enabled)
        assertArrayEquals(pt, c.seal("records", "r-1", pt))
    }
}
