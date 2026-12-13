package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Behaviour tests for the codec facade: round-trips, tamper, wrong key / wrong info,
 * legacy migration and the no-master plaintext fallback. These run the REAL call path
 * product code uses (Inf5Codec -> Inf5/Xts), not just the primitives.
 *
 * Master provisioning (AndroidKeyStore) is exercised in Inf512MasterProviderTest; here we
 * inject random masters directly so these tests stay hermetic on any JVM.
 */
class Inf5CodecTest {
    private fun codec() = Inf5Codec.create { Inf512MasterProvider.newMaster() }
    private fun disabled() = Inf5Codec.create { null }

    // ------------------------------------------------------------- GCM record path

    @Test fun sealOpen_roundTrip_throughRealCallPath() {
        val c = codec()
        val secret = "Cumulus ID session token".toByteArray()
        val env = c.seal("tokens", "session-42", secret)!!
        assertTrue(c.isInf5Envelope(env))
        assertEquals(Inf5.ALG_GCM, env[5].toInt())
        assertArrayEquals(secret, c.open("tokens", "session-42", env))
    }

    @Test fun nullPlaintext_roundTripsAsNull() {
        val c = codec()
        assertNull(c.seal("records", "r-1", null))
        assertNull(c.open("records", "r-1", null))
    }

    @Test fun infoStringBindsId_wrongRecordId_failsToOpen() {
        val c = codec()
        val env = c.seal("notes", "note-42", "hi".toByteArray())!!
        try {
            c.open("notes", "note-43", env)
            fail("envelope sealed for note-42 opened under note-43")
        } catch (_: Inf5Exception) { /* expected */ }
    }

    @Test fun wrongPurpose_failsToOpen() {
        val c = codec()
        val env = c.seal("notes", "note-42", "hi".toByteArray())!!
        try {
            c.open("prefs", "note-42", env)
            fail("cross-purpose replay accepted")
        } catch (_: Inf5Exception) { /* expected */ }
    }

    @Test fun wrongMaster_failsToOpen() {
        val pt = "hi".toByteArray()
        val env = codec().seal("records", "id-1", pt)!!
        val otherCodec = Inf5Codec.create { ByteArray(64) { 7 } } // fixed distinct master
        try {
            otherCodec.open("records", "id-1", env)
            fail("wrong master opened envelope")
        } catch (_: Inf5Exception) { /* expected */ }
    }

    @Test fun tamperOneCiphertextByte_openMustFail() {
        val c = codec()
        val env = c.seal("records", "rec-9", "payload".toByteArray())!!
        for (pos in intArrayOf(60, env.size - 1, 20)) {
            val bad = env.copyOf(); bad[pos] = (bad[pos].toInt() xor 0x01).toByte()
            try {
                c.open("records", "rec-9", bad)
                fail("tampered byte at $pos accepted")
            } catch (_: Inf5Exception) { /* expected: authentication failed */ }
        }
    }

    @Test fun freshSealsAreNonDeterministic_uniqueSaltsAndNonces() {
        val c = codec()
        val e1 = c.seal("records", "r", "x".toByteArray())!!
        val e2 = c.seal("records", "r", "x".toByteArray())!!
        assertNotEquals(e1.toList(), e2.toList())
    }

    // ------------------------------------------------------------- XTS file path

    @Test fun sealFileOpenFile_roundTrip_bindsSectorAndId() {
        val c = codec()
        val data = ByteArray(512) { it.toByte() } // a DB page
        val env = c.sealFile("dbpages", "messages.db", 17, data)
        assertEquals(Inf5.ALG_XTS, env[5].toInt())
        assertArrayEquals(data, c.openFile("dbpages", "messages.db", 17, env))
    }

    @Test fun sealFile_wrongSector_failsAuthentication() {
        val c = codec()
        val env = c.sealFile("dbpages", "messages.db", 17, ByteArray(64) { 3 })
        try {
            c.openFile("dbpages", "messages.db", 18, env)
            fail("sector-17 envelope decrypted under sector 18")
        } catch (_: Inf5Exception) { /* expected */ }
    }

    @Test fun sealFile_tamperFails() {
        val c = codec()
        val env = c.sealFile("files", "blob.bin", 3, ByteArray(100) { 5 })
        val bad = env.copyOf(); bad[env.size - 1] = (bad[env.size - 1].toInt() xor 1).toByte()
        try {
            c.openFile("files", "blob.bin", 3, bad)
            fail("tampered XTS envelope accepted")
        } catch (_: Inf5Exception) { /* expected */ }
    }

    @Test fun xts_below16Bytes_rejectedThroughFacade() {
        val c = codec()
        try {
            c.sealFile("files", "tiny.bin", 0, ByteArray(15))
            fail("XTS accepted <16 bytes")
        } catch (_: Inf5Exception) { /* expected: one error type for codec callers */ }
    }

    // ------------------------------------------------------------- Migration

    @Test fun migrate_plaintextBecomesEnvelope_andOpensBack() {
        val c = codec()
        val legacy = "old plaintext row".toByteArray()
        val migrated = c.migrateToGcm("records", "row-7", legacy)!!
        assertTrue(c.isInf5Envelope(migrated))
        assertArrayEquals(legacy, c.open("records", "row-7", migrated))
    }

    @Test fun migrate_alreadySealed_isIdempotent() {
        val c = codec()
        val once = c.seal("records", "row-7", "data".toByteArray())!!
        val twice = c.migrateToGcm("records", "row-7", once)!!
        assertArrayEquals(once, twice)
    }

    @Test fun migrate_nullStaysNull() {
        assertNull(codec().migrateToGcm("records", "x", null))
    }

    @Test fun open_returnsLegacyPlaintextUntouched_forOldRows() {
        val c = codec()
        val legacy = "pre-inf512 row".toByteArray()
        assertFalse(c.isInf5Envelope(legacy))
        assertArrayEquals(legacy, c.open("records", "legacy-row", legacy))
    }

    // ------------------------------------------------------------- No-master fallback

    @Test fun noMaster_sealAndOpen_stayPlaintext() {
        val d = disabled()
        assertFalse(d.enabled)
        val secret = "stored as-is".toByteArray()
        val out = d.seal("records", "r-1", secret)!!
        assertArrayEquals(secret, out)           // plaintext in, same bytes out
        assertArrayEquals(secret, d.open("records", "r-1", out))
        assertFalse(d.isInf5Envelope(out))       // nothing pretending to be encrypted
    }

    @Test fun noMaster_migrate_staysPlaintext() {
        val d = disabled()
        val legacy = "legacy".toByteArray()
        assertArrayEquals(legacy, d.migrateToGcm("records", "r", legacy)!!)
    }

    @Test fun noMaster_filePath_staysPlaintext() {
        val d = disabled()
        val data = ByteArray(128) { 9 }
        assertArrayEquals(data, d.sealFile("files", "f.bin", 1, data))
        assertArrayEquals(data, d.openFile("files", "f.bin", 1, data))
    }

    @Test fun fallbackEnabled_flagReflectsConfiguration() {
        assertTrue(codec().enabled)
        assertFalse(disabled().enabled)
    }
}
