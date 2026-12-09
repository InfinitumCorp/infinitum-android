package com.infinitum.core.crashlog

import com.infinitum.core.redact.PiiRedactor
import com.infinitum.core.redact.SecretRedactor

/**
 * One uncaught-exception record, already redacted and size-capped.
 *
 * Built once from a Throwable so the rest of the module never holds
 * references to live objects. Reports are local-only: nothing in this
 * module sends them anywhere.
 */
data class CrashReport(
    val timestampMillis: Long,
    val threadName: String,
    val exceptionClass: String,
    val message: String?,
    val stackFrames: List<String>,
    val causes: List<String>,
) {
    /** Human-readable text written to disk. Stable, line-based, UTF-8. */
    fun toText(): String = buildString {
        appendLine("timestamp_ms=$timestampMillis")
        appendLine("thread=$threadName")
        appendLine("exception=$exceptionClass")
        appendLine("message=${message ?: "<none>"}")
        appendLine("frames:")
        stackFrames.forEach { appendLine("  at $it") }
        causes.forEach { appendLine("caused_by=$it") }
    }

    companion object {
        const val MAX_MESSAGE_CHARS = 512
        const val MAX_FRAMES = 64
        const val MAX_CAUSES = 3
        const val TRUNCATION_MARK = "...[truncated]"
        private const val MAX_SCAN_CHARS = 8_192
        private val LINE_BREAKS = Regex("\r\n|[\r\n\u0085\u2028\u2029]")

        /** Builds a report from a throwable. Never throws for well-formed input. */
        fun from(timestampMillis: Long, threadName: String, throwable: Throwable): CrashReport {
            val causes = generateSequence(throwable.cause) { it.cause }
                .take(MAX_CAUSES)
                .map { cause -> "${cause.javaClass.name}: ${sanitizeMessage(cause.message)}" }
                .toList()
            return CrashReport(
                timestampMillis = timestampMillis,
                threadName = sanitizeMessage(threadName) ?: "",
                exceptionClass = throwable.javaClass.name,
                message = throwable.message?.let(::sanitizeMessage),
                stackFrames = throwable.stackTrace.take(MAX_FRAMES).map { it.toString() },
                causes = causes,
            )
        }

        /**
         * Redacts credentials ([SecretRedactor]) and personal data ([PiiRedactor]: e-mail, phone,
         * IP, card), puts the text on one line (so a message cannot forge report lines), then caps
         * the length.
         */
        internal fun sanitizeMessage(raw: String?): String? {
            if (raw == null) return null
            // Bound the regex work; the cap below cuts far shorter anyway.
            val bounded = raw.take(MAX_SCAN_CHARS)
            val secretsGone = SecretRedactor.redact(bounded)
            val redacted = PiiRedactor.redact(secretsGone).text
                .replace(LINE_BREAKS, " ")
            return if (redacted.length <= MAX_MESSAGE_CHARS) {
                redacted
            } else {
                redacted.take(MAX_MESSAGE_CHARS - TRUNCATION_MARK.length) + TRUNCATION_MARK
            }
        }
    }
}
