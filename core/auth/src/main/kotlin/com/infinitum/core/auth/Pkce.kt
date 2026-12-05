package com.infinitum.core.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** OAuth 2.0 PKCE helpers (RFC 7636), S256 method only. */
object Pkce {

    private const val VERIFIER_BYTES = 64 // 86 base64url chars, inside the 43..128 range the RFC allows

    /** A fresh high-entropy code verifier. */
    fun newVerifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(VERIFIER_BYTES)
        random.nextBytes(bytes)
        return base64Url(bytes)
    }

    /** code_challenge = BASE64URL(SHA256(ASCII(code_verifier))). */
    fun challengeFor(verifier: String): String {
        require(verifier.length in 43..128) { "PKCE verifier must be 43..128 characters" }
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    /** Opaque anti-CSRF state value sent with the authorization request. */
    fun newState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return base64Url(bytes)
    }

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
