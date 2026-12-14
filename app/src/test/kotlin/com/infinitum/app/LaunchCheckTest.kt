package com.infinitum.app

import com.infinitum.crypto.Inf5
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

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

    @Test
    fun statusAsync_doesNothingOnTheCallerUntilTheExecutorsRun() {
        val worker = ArrayDeque<Runnable>()
        val ui = ArrayDeque<Runnable>()
        var provided = false
        var delivered: String? = null

        LaunchCheck.statusAsync(
            worker = Executor { worker.add(it) },
            ui = Executor { ui.add(it) },
            masterProvider = { provided = true; null },
        ) { delivered = it }
        assertEquals(false, provided)

        worker.removeFirst().run()
        assertEquals(true, provided)
        assertEquals(null, delivered) // only the ui executor may deliver it

        ui.removeFirst().run()
        assertEquals("inf512-v1: plaintext fallback, round-trip OK$footer", delivered)
    }

    @Test
    fun statusAsync_callsTheProviderOnTheWorkerThread() {
        val done = CountDownLatch(1)
        var providerThread: Thread? = null

        LaunchCheck.statusAsync(
            worker = Executor { Thread(it).start() },
            ui = Executor { it.run() },
            masterProvider = { providerThread = Thread.currentThread(); null },
        ) { done.countDown() }

        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertNotSame(Thread.currentThread(), providerThread)
    }
}
