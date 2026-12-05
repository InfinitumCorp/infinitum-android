package com.infinitum.core.crashlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashRecorderTest {

    private class RecordingStore(private val fail: Boolean = false) : CrashReportStore {
        val saved = mutableListOf<CrashReport>()
        override fun save(report: CrashReport): Boolean {
            if (fail) throw IllegalStateException("disk gone")
            saved += report
            return true
        }
        override fun reports(): List<String> = emptyList()
        override fun clear(): Int = 0
    }

    private class RecordingHandler : Thread.UncaughtExceptionHandler {
        var calls = 0
        var lastThread: Thread? = null
        var lastError: Throwable? = null
        override fun uncaughtException(t: Thread, e: Throwable) {
            calls++
            lastThread = t
            lastError = e
        }
    }

    @Test
    fun `records the crash and delegates to the previous handler`() {
        val store = RecordingStore()
        val previous = RecordingHandler()
        val recorder = CrashRecorder(store, clock = { 555L }, delegate = previous)
        val thread = Thread("ui-thread")
        val error = IllegalStateException("boom")

        recorder.uncaughtException(thread, error)

        assertEquals(1, store.saved.size)
        assertEquals(555L, store.saved[0].timestampMillis)
        assertEquals("ui-thread", store.saved[0].threadName)
        assertEquals("boom", store.saved[0].message)
        assertEquals(1, previous.calls)
        assertSame(thread, previous.lastThread)
        assertSame(error, previous.lastError)
    }

    @Test
    fun `a failing store never hides the original crash from the previous handler`() {
        val previous = RecordingHandler()
        val recorder = CrashRecorder(RecordingStore(fail = true), delegate = previous)

        recorder.uncaughtException(Thread("bg"), RuntimeException("original"))

        assertEquals(1, previous.calls)
        assertEquals("original", previous.lastError?.message)
    }

    @Test
    fun `works with no previous handler and does not throw`() {
        val store = RecordingStore()
        val recorder = CrashRecorder(store, clock = { 1L }, delegate = null)
        recorder.uncaughtException(Thread("solo"), RuntimeException("alone"))
        assertEquals(1, store.saved.size)
    }

    @Test
    fun `install makes the recorder the default handler and keeps the old one as delegate`() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        val previous = RecordingHandler()
        Thread.setDefaultUncaughtExceptionHandler(previous)
        try {
            val store = RecordingStore()
            val installed = CrashRecorder.install(store)

            assertSame(installed, Thread.getDefaultUncaughtExceptionHandler())
            installed.uncaughtException(Thread("installed"), RuntimeException("x"))

            assertEquals(1, store.saved.size)
            assertEquals(1, previous.calls)
            assertTrue(store.saved[0].exceptionClass.endsWith("RuntimeException"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }
}
