package com.infinitum.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * API contract: every rejection from Inf5Codec reaches the caller as an Inf5Exception, so
 * product code needs exactly one catch ("data lost / bad input") and never crashes on an
 * IllegalStateException, IllegalArgumentException, AEADBadTagException or index error.
 */
class Inf5CodecErrorTypeTest {
    private val master = Inf512MasterProvider.newMaster()
    private val c = Inf5Codec.create { master }
    private val filePt = ByteArray(64) { (it * 3).toByte() }

    /** Fails unless [block] throws exactly Inf5Exception (not a subclass of anything else). */
    private fun expectInf5(what: String, block: () -> Unit) {
        try {
            block()
            fail("$what was accepted")
        } catch (e: Inf5Exception) {
            assertEquals(what, Inf5Exception::class.java, e.javaClass)
        } catch (e: Throwable) {
            fail("$what threw ${e.javaClass.name} instead of Inf5Exception: ${e.message}")
        }
    }

    @Test fun sealFile_shortInput_isInf5Exception() {
        for (n in 0 until 16) expectInf5("sealFile($n bytes)") { c.sealFile("files", "f", 0, ByteArray(n)) }
    }

    @Test fun sealFile_exactly16Bytes_roundTrips() {
        val pt = ByteArray(16) { it.toByte() }
        val env = c.sealFile("files", "f", 9, pt)
        org.junit.Assert.assertArrayEquals(pt, c.openFile("files", "f", 9, env))
    }

    @Test fun pipeInIds_isInf5Exception() {
        expectInf5("seal with '|' id") { c.seal("records", "a|b", "x".toByteArray()) }
        expectInf5("seal with '|' purpose") { c.seal("rec|ords", "a", "x".toByteArray()) }
        expectInf5("sealFile with '|' id") { c.sealFile("files", "a|b", 0, filePt) }
    }

    @Test fun open_truncatedGcmEnvelope_isInf5Exception() {
        val env = c.seal("records", "r", "hello".toByteArray())!!
        // Every truncation that still carries a valid header must fail authenticated, never index out.
        for (n in Inf5.HEADER_LEN until env.size) {
            expectInf5("open(truncated to $n)") { c.open("records", "r", env.copyOf(n)) }
        }
    }

    @Test fun open_tamperedGcm_isInf5Exception() {
        val env = c.seal("records", "r", "hello".toByteArray())!!
        for (i in Inf5.HEADER_LEN until env.size) {
            val bad = env.copyOf(); bad[i] = (bad[i].toInt() xor 0x01).toByte()
            expectInf5("open(flip byte $i)") { c.open("records", "r", bad) }
        }
    }

    @Test fun crossAlgorithm_isInf5Exception() {
        val gcm = c.seal("records", "r", ByteArray(40) { 1 })!!
        val xts = c.sealFile("files", "f", 2, filePt)
        expectInf5("open(XTS envelope)") { c.open("files", "f", xts) }
        expectInf5("openFile(GCM envelope)") { c.openFile("records", "r", 2, gcm) }
    }

    @Test fun openFile_truncatedXtsEnvelope_isInf5Exception() {
        val env = c.sealFile("files", "f", 4, filePt)
        for (n in Inf5.HEADER_LEN until env.size) {
            expectInf5("openFile(truncated to $n)") { c.openFile("files", "f", 4, env.copyOf(n)) }
        }
    }

    @Test fun openFile_wrongSectorOrId_isInf5Exception() {
        val env = c.sealFile("files", "f", 4, filePt)
        expectInf5("openFile(wrong sector)") { c.openFile("files", "f", 5, env) }
        expectInf5("openFile(wrong id)") { c.openFile("files", "g", 4, env) }
    }

    @Test fun damagedHeader_isInf5Exception() {
        val env = c.seal("records", "r", "hello".toByteArray())!!
        val badAlg = env.copyOf(); badAlg[5] = 9
        expectInf5("open(unknown alg)") { c.open("records", "r", badAlg) }
        expectInf5("migrateToGcm(unknown alg)") { c.migrateToGcm("records", "r", badAlg) }
        expectInf5("openFile(unknown alg)") { c.openFile("records", "r", 0, badAlg) }
    }

    @Test fun badMasterLength_isInf5Exception() {
        expectInf5("create(63-byte master)") { Inf5Codec.create { ByteArray(63) } }
        expectInf5("create(empty master)") { Inf5Codec.create { ByteArray(0) } }
    }
}
