package com.infinitum.app

import com.infinitum.crypto.Inf5
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchCheckTest {
    private val footer = "\nformat id: ${Inf5.FORMAT_ID}"

    @Test
    fun provisionedMaster_reportsRoundTripOk() {
        val status = LaunchCheck.status { ByteArray(Inf5.MASTER_LEN) { it.toByte() } }
        assertEquals("inf512-v1: master provisioned, round-trip OK$footer", status)
    }

    @Test
    fun noMaster_reportsPlaintextFallback() {
        val status = LaunchCheck.status { null }
        assertEquals("inf512-v1: plaintext fallback, round-trip OK$footer", status)
    }

    @Test
    fun providerMasterIsWipedAfterUse() {
        val master = ByteArray(Inf5.MASTER_LEN) { 7 }
        LaunchCheck.status { master }
        assertArrayEquals(ByteArray(Inf5.MASTER_LEN), master)
    }

    @Test
    fun wrongSizeMaster_reportsFailureAndIsWiped() {
        val master = ByteArray(Inf5.MASTER_LEN - 1) { 7 }
        val status = LaunchCheck.status { master }
        assertEquals("inf512-v1: codec error, round-trip FAILED$footer", status)
        assertArrayEquals(ByteArray(Inf5.MASTER_LEN - 1), master)
    }
}
