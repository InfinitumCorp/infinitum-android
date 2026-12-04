package com.infinitum.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceTest {

    @Test
    fun challengeMatchesRfc7636AppendixBVector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challengeFor(verifier))
    }

    @Test
    fun generatedVerifierIsWithinRfcLengthAndUrlSafe() {
        val verifier = Pkce.newVerifier()
        assertTrue(verifier.length in 43..128)
        assertTrue(verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test
    fun generatedVerifiersAreDifferent() {
        assertFalse(Pkce.newVerifier() == Pkce.newVerifier())
    }

    @Test(expected = IllegalArgumentException::class)
    fun shortVerifierIsRejected() {
        Pkce.challengeFor("too-short")
    }
}
