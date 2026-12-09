package com.infinitum.core.crashlog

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

        private val SECRET_PARAM = Regex(
            "(?i)(access_token|refresh_token|id_token|client_secret|password|passwd|api[_-]?key|secret|token|code)=([^&\\s,;]+)",
        )

        /** JSON-style `"access_token": "value"` pairs, e.g. a token endpoint body echoed in an exception. */
        private val SECRET_JSON = Regex(
            "(?i)\"(access_token|refresh_token|id_token|client_secret|password|passwd|api[_-]?key|secret|token|code|code_verifier)\"\\s*:\\s*\"[^\"]*\"",
        )

        /** `Authorization: Bearer <token>` or `Basic <credentials>` header values. */
        private val AUTH_SCHEME = Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+")

        /** Builds a report from a throwable. Never throws for well-formed input. */
        fun from(timestampMillis: Long, threadName: String, throwable: Throwable): CrashReport {
            val causes = generateSequence(throwable.cause) { it.cause }
                .take(MAX_CAUSES)
                .map { cause -> "${cause.javaClass.name}: ${sanitizeMessage(cause.message)}" }
                .toList()
            return CrashReport(
                timestampMillis = timestampMillis,
                threadName = threadName.take(MAX_MESSAGE_CHARS),
                exceptionClass = throwable.javaClass.name,
                message = throwable.message?.let(::sanitizeMessage),
                stackFrames = throwable.stackTrace.take(MAX_FRAMES).map { it.toString() },
                causes = causes,
            )
        }

        /** Redacts secret-looking query/form parameters, then caps the length. */
        internal fun sanitizeMessage(raw: String?): String? {
            if (raw == null) return null
            val redacted = SECRET_PARAM.replace(raw) { match -> "${match.groupValues[1]}=[redacted]" }
                .let { text -> SECRET_JSON.replace(text) { match -> "\"${match.groupValues[1]}\":\"[redacted]\"" } }
                .let { text -> AUTH_SCHEME.replace(text) { match -> "${match.groupValues[1]} [redacted]" } }
            return if (redacted.length <= MAX_MESSAGE_CHARS) {
                redacted
            } else {
                redacted.take(MAX_MESSAGE_CHARS - TRUNCATION_MARK.length) + TRUNCATION_MARK
            }
        }
    }
}
