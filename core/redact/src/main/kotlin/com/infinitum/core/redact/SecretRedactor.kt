package com.infinitum.core.redact

/**
 * Pure, offline redaction of credentials in free text (exception messages, pasted logs).
 *
 * Covers `name=value` query/form parameters with secret-looking names, JSON `"name": "value"`
 * pairs, and `Bearer` / `Basic` authorization values. The parameter or scheme name is kept and
 * the value becomes `[redacted]`, so the text stays readable. Idempotent.
 *
 * Use it before [PiiRedactor]: PII patterns do not know about tokens.
 */
object SecretRedactor {

    private val SECRET_PARAM = Regex(
        "(?i)(access_token|refresh_token|id_token|client_secret|code_verifier|password|passwd|api[_-]?key|secret|token|code)=([^&\\s,;]+)",
    )

    /**
     * JSON-style `"access_token": "value"` pairs, e.g. a token endpoint body echoed in an exception.
     * The value may contain escaped quotes (`\"`), so the whole string literal is consumed instead of
     * stopping at the first escaped quote and leaking the rest of the secret. A value cut off by
     * truncation (no closing quote) is redacted up to the end of the text.
     */
    private val SECRET_JSON = Regex(
        "(?i)\"(access_token|refresh_token|id_token|client_secret|password|passwd|api[_-]?key|secret|token|code|code_verifier)\"\\s*:\\s*\"(?:[^\"\\\\]|\\\\.)*(?:\"|$)",
    )

    /** `Authorization: Bearer <token>` or `Basic <credentials>` header values. */
    private val AUTH_SCHEME = Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+")

    fun redact(input: String): String =
        SECRET_PARAM.replace(input) { match -> "${match.groupValues[1]}=[redacted]" }
            .let { text -> SECRET_JSON.replace(text) { match -> "\"${match.groupValues[1]}\":\"[redacted]\"" } }
            .let { text -> AUTH_SCHEME.replace(text) { match -> "${match.groupValues[1]} [redacted]" } }
}
