package com.infinitum.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TokenResponseTest {

    private fun parse(body: String) = HttpTokenExchanger.parseTokenResponse(body)

    @Test
    fun normalResponseIsRead() {
        val r = parse("""{"access_token":"at","token_type":"Bearer","id_token":"a.b.c","expires_in":120}""")
        assertEquals("at", r.accessToken)
        assertEquals("a.b.c", r.idToken)
        assertEquals(120L, r.expiresInSeconds)
    }

    @Test
    fun nullOrMissingAccessTokenIsRefusedNotTurnedIntoTheTextNull() {
        assertThrows(IllegalStateException::class.java) { parse("""{"access_token":null}""") }
        assertThrows(IllegalStateException::class.java) { parse("""{"token_type":"Bearer"}""") }
        assertThrows(IllegalStateException::class.java) { parse("""{"access_token":42}""") }
        assertThrows(IllegalStateException::class.java) { parse("""{"access_token":"  "}""") }
    }

    @Test
    fun malformedBodyIsRefusedWithoutEchoingIt() {
        val e = assertThrows(IllegalStateException::class.java) { parse("<html>secret-ish-body</html>") }
        assertEquals("token response is not valid JSON", e.message)
    }

    @Test
    fun nullIdTokenIsAbsent() {
        assertNull(parse("""{"access_token":"at","id_token":null}""").idToken)
        assertNull(parse("""{"access_token":"at"}""").idToken)
    }

    @Test
    fun nonBearerTokenTypeIsRefused() {
        assertThrows(IllegalStateException::class.java) { parse("""{"access_token":"at","token_type":"mac"}""") }
        assertEquals("at", parse("""{"access_token":"at","token_type":"bearer"}""").accessToken)
    }

    @Test
    fun expiresInAcceptsNumberOrNumericTextAndDefaultsOtherwise() {
        assertEquals(60L, parse("""{"access_token":"at","expires_in":"60"}""").expiresInSeconds)
        assertEquals(3600L, parse("""{"access_token":"at","expires_in":null}""").expiresInSeconds)
        assertEquals(3600L, parse("""{"access_token":"at","expires_in":"soon"}""").expiresInSeconds)
        assertEquals(3600L, parse("""{"access_token":"at"}""").expiresInSeconds)
    }

    @Test
    fun malformedBodyThrows() {
        assertThrows(Exception::class.java) { parse("<html>502</html>") }
    }

    @Test
    fun emailClaimMustBeARealString() {
        fun idToken(payload: String) = "h." +
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".s"
        assertEquals("a@b.co", CumulusIdAuth.emailFromIdToken(idToken("""{"email":"a@b.co"}""")))
        assertNull(CumulusIdAuth.emailFromIdToken(idToken("""{"email":null}""")))
        assertNull(CumulusIdAuth.emailFromIdToken(idToken("""{"email":7}""")))
        assertNull(CumulusIdAuth.emailFromIdToken("not-a-jwt"))
    }
}
