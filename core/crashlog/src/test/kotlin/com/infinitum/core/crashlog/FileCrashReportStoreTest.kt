package com.infinitum.core.crashlog

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileCrashReportStoreTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("crashlog-test").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun report(ts: Long, msg: String) =
        CrashReport.from(ts, "main", RuntimeException(msg))

    @Test
    fun `save writes a file and reports returns newest first`() {
        val store = FileCrashReportStore(File(root, "crash"))
        assertTrue(store.save(report(1_000L, "first")))
        assertTrue(store.save(report(2_000L, "second")))

        val texts = store.reports()
        assertEquals(2, texts.size)
        assertTrue(texts[0].contains("message=second"))
        assertTrue(texts[1].contains("message=first"))
    }

    @Test
    fun `old reports are pruned beyond the limit and newest are kept`() {
        val store = FileCrashReportStore(File(root, "crash"), maxReports = 2)
        for (i in 1..5) store.save(report(i * 1_000L, "r$i"))

        val texts = store.reports()
        assertEquals(2, texts.size)
        assertTrue(texts[0].contains("message=r5"))
        assertTrue(texts[1].contains("message=r4"))
    }

    @Test
    fun `clear deletes all reports and returns the count`() {
        val store = FileCrashReportStore(File(root, "crash"))
        store.save(report(1L, "a"))
        store.save(report(2L, "b"))

        assertEquals(2, store.clear())
        assertTrue(store.reports().isEmpty())
        assertEquals(0, store.clear())
    }

    @Test
    fun `files that are not crash reports are never deleted or read`() {
        val dir = File(root, "crash").apply { mkdirs() }
        val keep = File(dir, "user-notes.txt").apply { writeText("keep me") }
        val store = FileCrashReportStore(dir, maxReports = 1)
        store.save(report(1L, "a"))
        store.save(report(2L, "b"))
        store.clear()

        assertTrue(keep.exists())
        assertEquals("keep me", keep.readText())
    }

    @Test
    fun `save returns false instead of throwing when the directory cannot be created`() {
        val blocker = File(root, "blocker").apply { writeText("i am a file") }
        val store = FileCrashReportStore(File(blocker, "crash"))
        assertFalse(store.save(report(1L, "a")))
        assertTrue(store.reports().isEmpty())
    }

    @Test
    fun `constructor rejects a non-positive limit`() {
        try {
            FileCrashReportStore(File(root, "crash"), maxReports = 0)
            throw AssertionError("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            assertEquals("maxReports must be positive", expected.message)
        }
    }
}
