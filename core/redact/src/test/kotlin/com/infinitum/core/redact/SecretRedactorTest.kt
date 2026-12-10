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
}
