package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * A codec without a master (provisioning failed this launch) may still meet envelopes sealed
 * on an earlier launch. It cannot open them, and must not return the ciphertext as user data.
 */
class Inf5CodecNoMasterTest {
    private val sealer = Inf5Codec.create { Inf512MasterProvider.newMaster() }
    private val disabled = Inf5Codec.create { null }
    private val pt = ByteArray(64) { it.toByte() }

    private fun gcm() = sealer.seal("records", "r-1", pt)!!
    private fun xts() = sealer.sealFile("files", "f-1", 3, pt)

    private fun rejected(expected: String, block: () -> Unit) {
        val e = assertThrows(Inf5Exception::class.java) { block() }
        assertEquals(expected, e.message)
    }

    @Test fun open_rejectsSealedEnvelopes() {
        for (env in listOf(gcm(), xts())) {
            rejected("no master key") { disabled.open("records", "r-1", env) }
        }
    }

    @Test fun openFile_rejectsSealedEnvelopes() {
        for (env in listOf(xts(), gcm())) {
            rejected("no master key") { disabled.openFile("files", "f-1", 3, env) }
        }
    }

    @Test fun open_rejectsDamagedHeader() {
        val env = gcm().also { it[5] = 0x7f }
        rejected("corrupt INF5 header") { disabled.open("records", "r-1", env) }
        rejected("corrupt INF5 header") { disabled.openFile("files", "f-1", 3, env) }
    }

    @Test fun migrate_leavesSealedEnvelopeUntouched() {
        val env = gcm()
        assertArrayEquals(env, disabled.migrateToGcm("records", "r-1", env))
    }

    @Test fun bareMagicLegacyPlaintext_stillPassesThrough() {
        val legacy = "INF5".toByteArray()
        assertArrayEquals(legacy, disabled.open("records", "r-1", legacy))
        assertArrayEquals(legacy, disabled.openFile("files", "f-1", 0, legacy))
    }
}
