package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A damaged INF5 header (truncated, or with a tampered version/alg byte) must surface as
 * [Inf5Exception], never be returned as "legacy plaintext" (which would hand ciphertext back
 * as user data and allow a one-byte downgrade of any envelope).
 */
class Inf5CorruptHeaderTest {
    private val c = Inf5Codec.create { Inf512MasterProvider.newMaster() }

    private fun expectThrow(what: String, block: () -> Any?) {
        try { block(); fail("$what: damaged envelope was accepted") } catch (_: Inf5Exception) { }
    }

    private fun gcmEnv() = c.seal("notes", "n-1", "secret note".toByteArray())!!
    private fun xtsEnv() = c.sealFile("files", "f-1", 3, ByteArray(64) { it.toByte() })

    @Test fun truncatedHeader_open_throws() {
        val env = gcmEnv()
        for (n in 5 until Inf5.HEADER_LEN) {
            val cut = env.copyOf(n)
            assertTrue(c.looksLikeDamagedEnvelope(cut))
            expectThrow("open len=$n") { c.open("notes", "n-1", cut) }
            expectThrow("migrate len=$n") { c.migrateToGcm("notes", "n-1", cut) }
        }
    }

    @Test fun tamperedAlgByte_open_throws() {
        val env = gcmEnv().also { it[5] = 7 }
        expectThrow("open alg=7") { c.open("notes", "n-1", env) }
        expectThrow("migrate alg=7") { c.migrateToGcm("notes", "n-1", env) }
    }

    @Test fun tamperedFlagBytes_open_throws() {
        for (i in intArrayOf(6, 7)) {
            val env = gcmEnv().also { it[i] = (it[i] + 1).toByte() }
            expectThrow("open byte$i") { c.open("notes", "n-1", env) }
        }
    }

    @Test fun tamperedFileHeader_openFile_throws() {
        val env = xtsEnv().also { it[5] = 9 }
        expectThrow("openFile alg=9") { c.openFile("files", "f-1", 3, env) }
        expectThrow("openFile truncated") { c.openFile("files", "f-1", 3, xtsEnv().copyOf(6)) }
    }

    @Test fun validHeaderButTruncatedBody_openFile_throwsInf5Exception() {
        // Previously an IndexOutOfBounds from copyOfRange escaped instead of Inf5Exception.
        expectThrow("openFile short body") { c.openFile("files", "f-1", 3, xtsEnv().copyOf(20)) }
        expectThrow("open short body") { c.open("notes", "n-1", gcmEnv().copyOf(20)) }
    }

    @Test fun tamperedVersionByte_isNeverReturnedAsPlaintext() {
        val noMaster = Inf5Codec.create { null }
        val gcm = gcmEnv()
        val xts = xtsEnv()
        for (v in 0..255) {
            if (v == 1) continue // the genuine version
            val g = gcm.copyOf().also { it[4] = v.toByte() }
            val x = xts.copyOf().also { it[4] = v.toByte() }
            expectThrow("open ver=$v") { c.open("notes", "n-1", g) }
            expectThrow("migrate ver=$v") { c.migrateToGcm("notes", "n-1", g) }
            expectThrow("openFile ver=$v") { c.openFile("files", "f-1", 3, x) }
            expectThrow("no-master open ver=$v") { noMaster.open("notes", "n-1", g) }
            expectThrow("no-master openFile ver=$v") { noMaster.openFile("files", "f-1", 3, x) }
        }
    }

    @Test fun genuineLegacyPlaintext_stillPassesThrough() {
        for (s in listOf("INF5", "INF5 release notes", "hello", "")) {
            val b = s.toByteArray()
            assertFalse(c.looksLikeDamagedEnvelope(b))
            assertArrayEquals(b, c.open("notes", "n-1", b))
            assertArrayEquals(b, c.open("notes", "n-1", c.migrateToGcm("notes", "n-1", b)))
        }
        val file = "INF5 legacy file contents!".toByteArray()
        assertArrayEquals(file, c.openFile("files", "f-1", 0, file))
    }
}
