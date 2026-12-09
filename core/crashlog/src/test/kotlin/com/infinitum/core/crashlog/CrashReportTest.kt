package com.infinitum.core.crashlog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class CrashReportTest {

    @Test
    fun `short message is kept as is`() {
        val report = CrashReport.from(1L, "main", IllegalStateException("bad state"))
        assertEquals("bad state", report.message)
        assertEquals("java.lang.IllegalStateException", report.exceptionClass)
    }

    @Test
    fun `long message is capped and marked as truncated`() {
        val long = "x".repeat(CrashReport.MAX_MESSAGE_CHARS * 3)
        val message = CrashReport.from(1L, "main", RuntimeException(long)).message!!
        assertEquals(CrashReport.MAX_MESSAGE_CHARS, message.length)
        assertTrue(message.endsWith(CrashReport.TRUNCATION_MARK))
    }

    @Test
    fun `secret-looking parameters are redacted and other text is kept`() {
        val raw = "callback failed: access_token=abc123&state=keep&refresh_token=zzz"
        val message = CrashReport.from(1L, "main", RuntimeException(raw)).message
        assertEquals("callback failed: access_token=[redacted]&state=keep&refresh_token=[redacted]", message)
    }

    @Test
    fun `redaction is case-insensitive and covers password and api key`() {
        val message = CrashReport.sanitizeMessage("PASSWORD=hunter2 api_key=sk-1 user=ok")
        assertEquals("PASSWORD=[redacted] api_key=[redacted] user=ok", message)
    }

    @Test
    fun `null message stays null and renders as none`() {
        val report = CrashReport.from(1L, "main", NullPointerException())
        assertNull(report.message)
        assertTrue(report.toText().contains("message=<none>"))
    }

    @Test
    fun `stack frames are capped`() {
        val throwable = RuntimeException("deep")
        throwable.stackTrace = Array(CrashReport.MAX_FRAMES + 20) {
            StackTraceElement("com.example.Deep", "f$it", "Deep.kt", it + 1)
        }
        val report = CrashReport.from(1L, "main", throwable)
        assertEquals(CrashReport.MAX_FRAMES, report.stackFrames.size)
        assertEquals("com.example.Deep.f0(Deep.kt:1)", report.stackFrames.first())
    }

    @Test
    fun `cause chain is capped at three levels`() {
        var t: Throwable = RuntimeException("c5")
        for (i in 4 downTo 1) t = RuntimeException("c$i", t)
        val report = CrashReport.from(1L, "main", t)
        // Outermost is c1; causes are c2..c5, capped to the first three.
        assertEquals(CrashReport.MAX_CAUSES, report.causes.size)
        assertTrue(report.causes[0].endsWith(": c2"))
        assertTrue(report.causes[2].endsWith(": c4"))
    }

    @Test
    fun `text output has stable line-based layout`() {
        val throwable = IllegalArgumentException("oops")
        throwable.stackTrace = arrayOf(StackTraceElement("com.example.A", "run", "A.kt", 7))
        val text = CrashReport.from(42L, "worker-1", throwable).toText()
        val lines = text.lines()
        assertEquals("timestamp_ms=42", lines[0])
        assertEquals("thread=worker-1", lines[1])
        assertEquals("exception=java.lang.IllegalArgumentException", lines[2])
        assertEquals("message=oops", lines[3])
        assertEquals("frames:", lines[4])
        assertEquals("  at com.example.A.run(A.kt:7)", lines[5])
    }

    @Test
    fun `thread name is capped`() {
        val report = CrashReport.from(1L, "t".repeat(2000), RuntimeException())
        assertEquals(CrashReport.MAX_MESSAGE_CHARS, report.threadName.length)
        assertFalse(report.toText().isEmpty())
    }

    @Test
    fun `json secrets and bearer tokens are redacted`() {
        val message = CrashReport.sanitizeMessage(
            "body {\"access_token\": \"eyJabc.def\", \"code_verifier\":\"v1\", \"user\":\"ok\"} Authorization: Bearer abc.DEF-123",
        )
        assertEquals(
            "body {\"access_token\":\"[redacted]\", \"code_verifier\":\"[redacted]\", \"user\":\"ok\"} Authorization: Bearer [redacted]",
            message,
        )
    }

    @Test
    fun `personal data in messages, causes and thread names is redacted`() {
        val cause = IllegalArgumentException("lookup jane@example.com from 10.0.0.7")
        val report = CrashReport.from(
            1L,
            "sync jane@example.com",
            RuntimeException("User jane@example.com not found for +7 912 345 67 89", cause),
        )
        assertEquals("User [email] not found for [phone]", report.message)
        assertEquals("java.lang.IllegalArgumentException: lookup [email] from [ip]", report.causes.single())
        assertEquals("sync [email]", report.threadName)
        assertFalse(report.toText().contains("jane@"))
    }

    @Test
    fun `line breaks in a message cannot forge report lines`() {
        val report = CrashReport.from(1L, "main", RuntimeException("x\nframes:\r\n  at Fake y"))
        assertEquals("x frames:   at Fake y", report.message)
        val lines = report.toText().lines()
        assertEquals(1, lines.count { it == "frames:" })
        assertFalse(lines.any { it.startsWith("  at Fake") })
    }
}
