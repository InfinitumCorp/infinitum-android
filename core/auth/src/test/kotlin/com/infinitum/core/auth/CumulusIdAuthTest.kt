package com.infinitum.core.auth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CumulusIdAuthTest {

    private val config = CumulusIdConfig(clientId = "metatron-android", redirectUri = "com.infinitum.metatron://callback")

    private class MemoryStore : SessionStore {
        var session: CumulusSession? = null
        override fun load() = session
        override fun save(session: CumulusSession) { this.session = session }
        override fun clear() { session = null }
    }

    private class FakeExchanger(private val result: TokenResult? = null) : TokenExchanger {
        var lastVerifier: String? = null
        override suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult {
            lastVerifier = verifier
            return result ?: error("exchange should not be called")
        }
    }

    @Test
    fun defaultIssuerIsCumulusIdAndRussiaMirrorCanBeSet() {
        assertEquals("https://id.cumuluscloud.app/oauth/authorize", config.authorizeEndpoint)
        val mirror = config.copy(issuer = "https://mirror.example.ru/")
        assertEquals("https://mirror.example.ru/oauth/token", mirror.tokenEndpoint)
    }

    @Test(expected = IllegalArgumentException::class)
    fun plainHttpIssuerIsRejected() {
        CumulusIdConfig(issuer = "http://insecure.example", clientId = "x", redirectUri = "a://b")
    }

    @Test
    fun authorizeUrlCarriesPkceAndStateParameters() {
        val url = CumulusIdAuth.buildAuthorizeUrl(config, state = "st8", codeChallenge = "chal", createAccount = false)
        assertTrue(url.startsWith("https://id.cumuluscloud.app/oauth/authorize?"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=chal"))
        assertTrue(url.contains("state=st8"))
        assertTrue(url.contains("client_id=metatron-android"))
        assertFalse(url.contains("screen_hint"))
    }

    @Test
    fun createAccountAddsSignupHintToSameFlow() {
        val url = CumulusIdAuth.buildAuthorizeUrl(config, state = "s", codeChallenge = "c", createAccount = true)
        assertTrue(url.contains("screen_hint=signup"))
        assertTrue(url.contains("prompt=create"))
    }

    @Test
    fun callbackQueryIsParsedAndDecoded() {
        val parsed = CumulusIdAuth.parseCallbackQuery("com.infinitum.metatron://callback?code=a%2Bb&state=xyz#frag")
        assertEquals("a+b", parsed["code"])
        assertEquals("xyz", parsed["state"])
    }

    @Test
    fun mismatchedStateFailsWithoutExchangingCode() = runBlocking {
        val store = MemoryStore()
        val exchanger = FakeExchanger()
        val auth = CumulusIdAuth(config, exchanger, store)
        auth.beginSignIn(createAccount = false)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=forged")
        assertTrue(result is AuthState.Failed)
        assertNull(store.session)
        assertNull(exchanger.lastVerifier)
    }

    @Test
    fun validCallbackStoresSessionAndSignsIn() = runBlocking {
        val store = MemoryStore()
        val exchanger = FakeExchanger(TokenResult(accessToken = "at", idToken = null, expiresInSeconds = 3600))
        val auth = CumulusIdAuth(config, exchanger, store, clock = { 1_000L })
        val url = auth.beginSignIn(createAccount = true)
        val state = CumulusIdAuth.parseCallbackQuery(url)["state"]
        assertNotNull(state)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
        assertTrue(result is AuthState.SignedIn)
        assertEquals("at", store.session?.accessToken)
        assertEquals(1_000L + 3_600_000L, store.session?.expiresAtMillis)
        assertNotNull(exchanger.lastVerifier)
        assertTrue(auth.isSignedIn())
    }

    @Test
    fun signOutClearsStoredSession() = runBlocking {
        val store = MemoryStore()
        store.session = CumulusSession("at", null, null, expiresAtMillis = Long.MAX_VALUE)
        val auth = CumulusIdAuth(config, FakeExchanger(), store)
        assertTrue(auth.state.value is AuthState.SignedIn)
        auth.signOut()
        assertNull(store.session)
        assertEquals(AuthState.SignedOut, auth.state.value)
    }

    @Test
    fun validStoredSessionIsRestoredAtStartup() {
        val store = MemoryStore()
        store.session = CumulusSession("at", null, "a@b.c", expiresAtMillis = 5_000L)
        val auth = CumulusIdAuth(config, FakeExchanger(), store, clock = { 1_000L })
        assertTrue(auth.state.value is AuthState.SignedIn)
        assertTrue(auth.isSignedIn())
    }

    @Test
    fun expiredStoredSessionStartsSignedOut() {
        val store = MemoryStore()
        store.session = CumulusSession("at", null, "a@b.c", expiresAtMillis = 5_000L)
        val auth = CumulusIdAuth(config, FakeExchanger(), store, clock = { 5_000L })
        assertEquals(AuthState.SignedOut, auth.state.value)
        assertFalse(auth.isSignedIn())
    }

    @Test
    fun providerErrorIsSurfacedAsFailure() = runBlocking {
        val auth = CumulusIdAuth(config, FakeExchanger(), MemoryStore())
        auth.beginSignIn(createAccount = false)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?error=access_denied")
        assertEquals(AuthState.Failed("Cumulus ID returned: access_denied"), result)
    }
}
