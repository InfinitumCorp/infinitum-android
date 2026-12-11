package com.infinitum.core.redact

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SecretRedactorTest {

    @Test
    fun plainTextIsUnchanged() {
        val input = "sync finished in 812 ms, 3 items"
        assertEquals(input, SecretRedactor.redact(input))
    }

    @Test
    fun queryParametersAreRedacted() {
        val out = SecretRedactor.redact("GET /cb?code=abc123&state=xyz&access_token=tok456")
        assertEquals("GET /cb?code=[redacted]&state=xyz&access_token=[redacted]", out)
    }

    @Test
    fun codeVerifierParameterIsRedacted() {
        val out = SecretRedactor.redact("grant_type=authorization_code&code_verifier=s3cretVerifier&client_id=app")
        assertFalse(out, out.contains("s3cretVerifier"))
        assertEquals("grant_type=authorization_code&code_verifier=[redacted]&client_id=app", out)
    }

    @Test
    fun jsonValuesAreRedacted() {
        val out = SecretRedactor.redact("""{"access_token": "tok", "token_type":"Bearer"}""")
        assertEquals("""{"access_token":"[redacted]", "token_type":"Bearer"}""", out)
    }

    @Test
    fun jsonValueWithEscapedQuoteDoesNotLeakItsTail() {
        val out = SecretRedactor.redact("""{"password":"ab\"cdSECRET","user":"x"}""")
        assertFalse(out, out.contains("SECRET"))
        assertEquals("""{"password":"[redacted]","user":"x"}""", out)
    }

    @Test
    fun truncatedJsonValueIsRedactedToTheEnd() {
        val out = SecretRedactor.redact("""body={"refresh_token":"partialSECRET""")
        assertFalse(out, out.contains("SECRET"))
    }

    @Test
    fun authorizationSchemesAreRedacted() {
        assertEquals("Authorization: Bearer [redacted]", SecretRedactor.redact("Authorization: Bearer eyJhbGciOi.x-y_z"))
        assertEquals("Authorization: Basic [redacted]", SecretRedactor.redact("Authorization: Basic dXNlcjpwYXNz"))
    }

    @Test
    fun redactionIsIdempotent() {
        val once = SecretRedactor.redact("""token=a&{"secret":"b\"c"} Bearer d""")
        assertEquals(once, SecretRedactor.redact(once))
    }

    @Test
    fun headerStyleSecretsAreRedacted() {
        assertEquals("X-Api-Key: [redacted]", SecretRedactor.redact("X-Api-Key: abc123def"))
        assertEquals("password: [redacted] (len 7)", SecretRedactor.redact("password: hunter2 (len 7)"))
        assertEquals("api_key:[redacted], retry", SecretRedactor.redact("api_key:k-99, retry"))
    }

    @Test
    fun cookieHeaderValueIsRedactedToEndOfLine() {
        val out = SecretRedactor.redact("Cookie: sid=s3ss10n; theme=dark\nnext line")
        assertEquals("Cookie: [redacted]\nnext line", out)
        assertFalse(out, out.contains("s3ss10n"))
    }

    @Test
    fun headerRedactionLeavesJsonAndNonSecretNamesAlone() {
        assertEquals("""{"password":"[redacted]"}""", SecretRedactor.redact("""{"password": "pw"}"""))
        assertEquals("passwords: 3 changed", SecretRedactor.redact("passwords: 3 changed"))
        assertEquals("keypassword: x", SecretRedactor.redact("keypassword: x"))
    }

    @Test
    fun headerRedactionIsIdempotent() {
        val once = SecretRedactor.redact("X-Api-Key: abc\nCookie: a=b; c=d\npassword: pw")
        assertEquals(once, SecretRedactor.redact(once))
        assertEquals("X-Api-Key: [redacted]\nCookie: [redacted]\npassword: [redacted]", once)
    }

    @Test
    fun quotedHeaderValueIsRedactedWhole() {
        assertEquals("password: [redacted] next", SecretRedactor.redact("password: \"hunter 2\" next"))
        assertEquals("X-Api-Key: [redacted]", SecretRedactor.redact("X-Api-Key: \"a\\\"b\""))
    }
}
