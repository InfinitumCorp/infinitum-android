package com.infinitum.core.redact

/**
 * Pure, offline redaction of credentials in free text (exception messages, pasted logs).
 *
 * Covers `name=value` query/form parameters with secret-looking names, JSON `"name": "value"`
 * pairs, header-style `name: value` pairs (API keys, passwords, cookies), and `Bearer` / `Basic`
 * authorization values. The parameter or scheme name is kept and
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

    /**
     * Header- or log-style `name: value` pairs, e.g. `X-Api-Key: abc`, `password: hunter2` pasted
     * from a log. The name is kept and the value (one token) becomes `[redacted]`. A value that is
     * already `[redacted]` is left alone, and a quoted value goes as a whole, so redaction stays idempotent.
     */
    private val SECRET_HEADER = Regex(
        "(?i)(?<![\\w-])(x-api-key|x-auth-token|api[_-]?key|client_secret|access_token|refresh_token|id_token|password|passwd)(\\s*:[ \\t]*+)(?!\\[redacted])(?:\"(?:[^\"\\\\\\r\\n]|\\\\.)*\"?|[^\\s,;&\"]+)",
    )

    /** `Cookie:` / `Set-Cookie:` header values carry session ids; everything up to the end of the line goes. */
    private val COOKIE_HEADER = Regex("(?im)(?<![\\w-])(cookie|set-cookie)(\\s*:[ \\t]*+)(?!\\[redacted])[^\\r\\n]+")

    /** `Authorization: Bearer <token>` or `Basic <credentials>` header values. */
    private val AUTH_SCHEME = Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+")

    fun redact(input: String): String =
        SECRET_PARAM.replace(input) { match -> "${match.groupValues[1]}=[redacted]" }
            .let { text -> SECRET_JSON.replace(text) { match -> "\"${match.groupValues[1]}\":\"[redacted]\"" } }
            .let { text -> SECRET_HEADER.replace(text) { match -> "${match.groupValues[1]}${match.groupValues[2]}[redacted]" } }
            .let { text -> COOKIE_HEADER.replace(text) { match -> "${match.groupValues[1]}${match.groupValues[2]}[redacted]" } }
            .let { text -> AUTH_SCHEME.replace(text) { match -> "${match.groupValues[1]} [redacted]" } }
}
