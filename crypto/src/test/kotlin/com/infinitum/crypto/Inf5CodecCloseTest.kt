package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/**
 * Key hygiene: Inf5Codec.close() zeroes the codec's private master copy and every later call
 * fails with Inf5Exception. It must never fall back to sealing under the wiped (all-zero) key
 * or to plaintext. The derived-key wiping in Inf5/Xts must not touch caller-owned arrays or
 * change any output.
 */
class Inf5CodecCloseTest {
    private val pt = "close me".toByteArray()
    private val filePt = ByteArray(48) { it.toByte() }

    private fun expectClosed(what: String, block: () -> Unit) {
        try { block(); fail("$what worked on a closed codec") } catch (e: Inf5Exception) {
            assertEquals("codec closed", e.message)
        }
    }

    @Test fun everyOperationFailsAfterClose() {
        val master = Inf512MasterProvider.newMaster()
        val c = Inf5Codec.create { master }
        val env = c.seal("records", "r-1", pt)!!
        val fenv = c.sealFile("files", "f-1", 3, filePt)
        c.close()
        expectClosed("seal") { c.seal("records", "r-1", pt) }
        expectClosed("open") { c.open("records", "r-1", env) }
        expectClosed("migrateToGcm") { c.migrateToGcm("records", "r-1", pt) }
        expectClosed("sealFile") { c.sealFile("files", "f-1", 3, filePt) }
        expectClosed("openFile") { c.openFile("files", "f-1", 3, fenv) }
        // Null input must not slip past the closed check either.
        expectClosed("seal(null)") { c.seal("records", "r-1", null) }
    }

    @Test fun envelopesSealedBeforeCloseStillOpenWithTheRealMaster() {
        val master = Inf512MasterProvider.newMaster()
        val keep = master.copyOf()
        val c = Inf5Codec.create { master }
        val env = c.seal("records", "r-1", pt)!!
        val fenv = c.sealFile("files", "f-1", 3, filePt)
        c.close()
        // close() wipes only the codec's own copy, never the caller's array.
        assertArrayEquals(keep, master)
        val fresh = Inf5Codec.create { keep }
        assertArrayEquals(pt, fresh.open("records", "r-1", env))
        assertArrayEquals(filePt, fresh.openFile("files", "f-1", 3, fenv))
    }

    @Test fun closeIsIdempotentAndReportsState() {
        val c = Inf5Codec.create { Inf512MasterProvider.newMaster() }
        assertTrue(c.enabled); assertFalse(c.isClosed)
        c.close(); c.close()
        assertTrue(c.isClosed); assertFalse(c.enabled)
    }

    @Test fun plaintextFallbackCodecAlsoRefusesAfterClose() {
        val c = Inf5Codec.create { null }
        assertArrayEquals(pt, c.seal("records", "r-1", pt))
        c.close()
        expectClosed("fallback seal") { c.seal("records", "r-1", pt) }
        expectClosed("fallback open") { c.open("records", "r-1", pt) }
    }

    @Test fun useBlockClosesTheCodec() {
        val c = Inf5Codec.create { Inf512MasterProvider.newMaster() }
        c.use { assertArrayEquals(pt, it.open("records", "r-1", it.seal("records", "r-1", pt))) }
        assertTrue(c.isClosed)
    }

    @Test fun closeRacingSealersNeverYieldsAZeroKeyEnvelope() {
        val master = Inf512MasterProvider.newMaster()
        val keep = master.copyOf()
        val c = Inf5Codec.create { master }
        val sealed = Collections.synchronizedList(mutableListOf<ByteArray>())
        val unexpected = AtomicReference<Throwable?>(null)
        val start = CountDownLatch(1)
        val workers = (0 until 4).map {
            Thread {
                start.await()
                try {
                    while (true) sealed.add(c.seal("records", "r-race", pt)!!)
                } catch (e: Inf5Exception) {
                    if (e.message != "codec closed") unexpected.set(e)
                } catch (t: Throwable) { unexpected.set(t) }
            }.apply { start() }
        }
        start.countDown()
        Thread.sleep(50)
        c.close()
        workers.forEach { it.join(10_000) }
        unexpected.get()?.let { throw it }
        assertTrue("workers sealed nothing", sealed.isNotEmpty())
        val info = Inf5.info(Inf5Codec.PRODUCT, "records", "r-race")
        // Every envelope written before/around close must open under the real master.
        synchronized(sealed) { sealed.forEach { assertArrayEquals(pt, Inf5.openGcm(keep, info, it)) } }
    }

    @Test fun hkdfWipingDoesNotTouchInputsOrChangeOutput() {
        val ikm = ByteArray(64) { (it * 7).toByte() }; val salt = ByteArray(32) { 9 }
        val ikmCopy = ikm.copyOf(); val saltCopy = salt.copyOf()
        val long = Inf5.hkdfSha512(ikm, salt, "x", 200)
        val short = Inf5.hkdfSha512(ikm, salt, "x", 100)
        assertArrayEquals(ikmCopy, ikm); assertArrayEquals(saltCopy, salt)
        // HKDF output for a shorter L is a prefix of the longer one (RFC 5869 T(1)|T(2)|...).
        assertArrayEquals(long.copyOf(100), short)
        assertFalse("output must not be zeroed", long.all { it == 0.toByte() })
        assertEquals(0, Inf5.hkdfSha512(ikm, salt, "x", 0).size)
    }

    @Test fun xtsWipingDoesNotTouchCallerMaster() {
        val master = Inf512MasterProvider.newMaster(); val keep = master.copyOf()
        val info = Inf5.info(Inf5Codec.PRODUCT, "files", "f-1")
        val env = Xts.seal(master, info, filePt, Xts.tweakFromSector(1))
        assertArrayEquals(keep, master)
        assertArrayEquals(filePt, Xts.open(master, info, env))
        assertArrayEquals(keep, master)
        val key = ByteArray(64) { it.toByte() }; val keyKeep = key.copyOf()
        Xts.crypt(key, Xts.tweakFromSector(0), filePt, true)
        assertArrayEquals(keyKeep, key)
    }
}
