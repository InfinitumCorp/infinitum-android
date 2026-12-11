package com.infinitum.core.auth

import kotlinx.coroutines.launch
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
    fun sessionExpiredBecomesTrueOnceTheTokenRunsOutWhileRunning() {
        val store = MemoryStore()
        store.session = CumulusSession("at", null, "a@b.c", expiresAtMillis = 5_000L)
        var now = 1_000L
        val auth = CumulusIdAuth(config, FakeExchanger(), store, clock = { now })
        assertTrue(auth.state.value is AuthState.SignedIn)
        assertFalse(auth.sessionExpired())
        now = 4_999L
        assertFalse(auth.sessionExpired())
        now = 5_000L
        assertTrue(auth.sessionExpired())
        // The state itself does not change until the activity signs out.
        assertTrue(auth.state.value is AuthState.SignedIn)
        auth.signOut()
        assertFalse(auth.sessionExpired())
        assertEquals(null, store.session)
    }

    @Test
    fun sessionExpiredIsFalseWhenNotSignedIn() {
        var now = 0L
        val auth = CumulusIdAuth(config, FakeExchanger(), MemoryStore(), clock = { now })
        assertFalse(auth.sessionExpired())
        auth.beginSignIn(createAccount = false)
        now = Long.MAX_VALUE
        assertFalse(auth.sessionExpired())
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

    @Test
    fun malformedPercentEncodingIsSkippedNotThrown() {
        val parsed = CumulusIdAuth.parseCallbackQuery("com.infinitum.metatron://callback?code=%zz&state=ok&bad%=1")
        assertNull(parsed["code"])
        assertEquals("ok", parsed["state"])
    }

    @Test
    fun malformedCallbackFailsCleanly() = runBlocking {
        val auth = CumulusIdAuth(config, FakeExchanger(), MemoryStore())
        auth.beginSignIn(createAccount = false)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=%E0%A4%A&state=%")
        assertTrue(result is AuthState.Failed)
    }

    @Test
    fun repeatedStateIsRejectedAsAmbiguous() = runBlocking {
        val exchanger = FakeExchanger(TokenResult("at", null, 60))
        val auth = CumulusIdAuth(config, exchanger, MemoryStore())
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state&state=forged")
        assertTrue(result is AuthState.Failed)
        assertNull(exchanger.lastVerifier)
    }

    @Test
    fun providerErrorTextIsReducedToSafeCode() = runBlocking {
        val auth = CumulusIdAuth(config, FakeExchanger(), MemoryStore())
        auth.beginSignIn(createAccount = false)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?error=Call+%2B7+now%3Cscript%3E")
        assertEquals(AuthState.Failed("Cumulus ID returned: Call7nowscript"), result)
    }

    @Test
    fun hugeOrNegativeExpiresInIsClamped() = runBlocking {
        for ((expiresIn, expected) in listOf(Long.MAX_VALUE to 1_000L + CumulusIdAuth.MAX_TTL_SECONDS * 1000, -5L to 1_000L)) {
            val store = MemoryStore()
            val auth = CumulusIdAuth(config, FakeExchanger(TokenResult("at", null, expiresIn)), store, clock = { 1_000L })
            val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
            auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
            assertEquals(expected, store.session?.expiresAtMillis)
        }
    }

    @Test
    fun blankAccessTokenIsNotStored() = runBlocking {
        val store = MemoryStore()
        val auth = CumulusIdAuth(config, FakeExchanger(TokenResult("  ", null, 60)), store)
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
        assertTrue(result is AuthState.Failed)
        assertNull(store.session)
    }

    private class PersistingStore : SessionStore {
        var session: CumulusSession? = null
        var pendingRecord: PendingAuthorization? = null
        override fun load() = session
        override fun save(session: CumulusSession) { this.session = session }
        override fun clear() { session = null }
        override fun savePending(pending: PendingAuthorization) { pendingRecord = pending }
        override fun loadPending() = pendingRecord
        override fun clearPending() { pendingRecord = null }
    }

    @Test
    fun signInSurvivesActivityOrProcessRecreation() = runBlocking {
        val store = PersistingStore()
        val first = CumulusIdAuth(config, FakeExchanger(), store, clock = { 1_000L })
        val state = CumulusIdAuth.parseCallbackQuery(first.beginSignIn(createAccount = false))["state"]
        assertNotNull(store.pendingRecord)
        // A new CumulusIdAuth (new container after recreation) finishes the same sign-in.
        val exchanger = FakeExchanger(TokenResult("at", null, 60))
        val second = CumulusIdAuth(config, exchanger, store, clock = { 2_000L })
        val result = second.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
        assertTrue(result is AuthState.SignedIn)
        assertEquals(store.pendingRecord, null)
        assertNotNull(exchanger.lastVerifier)
    }

    @Test
    fun persistedPendingExpiresAfterTtl() = runBlocking {
        val store = PersistingStore()
        val first = CumulusIdAuth(config, FakeExchanger(), store, clock = { 0L })
        val state = CumulusIdAuth.parseCallbackQuery(first.beginSignIn(createAccount = false))["state"]
        val exchanger = FakeExchanger(TokenResult("at", null, 60))
        val late = CumulusIdAuth(config, exchanger, store, clock = { CumulusIdAuth.PENDING_TTL_MILLIS + 1 })
        val result = late.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
        assertTrue(result is AuthState.Failed)
        assertNull(exchanger.lastVerifier)
    }

    @Test
    fun replayedCallbackDoesNotSignOutSignedInPerson() = runBlocking {
        val store = PersistingStore()
        store.session = CumulusSession("at", null, null, expiresAtMillis = Long.MAX_VALUE)
        val auth = CumulusIdAuth(config, FakeExchanger(), store)
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=old")
        assertTrue(result is AuthState.SignedIn)
        assertTrue(auth.state.value is AuthState.SignedIn)
    }

    @Test
    fun signOutDropsPendingAuthorization() {
        val store = PersistingStore()
        val auth = CumulusIdAuth(config, FakeExchanger(), store)
        auth.beginSignIn(createAccount = false)
        auth.signOut()
        assertNull(store.pendingRecord)
    }

    @Test
    fun forgedRedirectDoesNotConsumeTheSignInInFlight() = runBlocking {
        val store = PersistingStore()
        val exchanger = FakeExchanger(TokenResult("at", null, 60))
        val auth = CumulusIdAuth(config, exchanger, store)
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        // Another app fires the callback scheme with a wrong state, or a stateless error.
        assertTrue(auth.completeSignIn("com.infinitum.metatron://callback?code=evil&state=forged") is AuthState.Failed)
        assertTrue(auth.completeSignIn("com.infinitum.metatron://callback?error=access_denied") is AuthState.Failed)
        assertNull(exchanger.lastVerifier)
        assertNotNull(store.pendingRecord)
        // The genuine redirect still completes.
        val result = auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state")
        assertTrue(result is AuthState.SignedIn)
        assertNull(store.pendingRecord)
    }

    @Test
    fun matchingProviderErrorConsumesTheSignIn() = runBlocking {
        val store = PersistingStore()
        val auth = CumulusIdAuth(config, FakeExchanger(), store)
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        val result = auth.completeSignIn("com.infinitum.metatron://callback?error=access_denied&state=$state")
        assertEquals(AuthState.Failed("Cumulus ID returned: access_denied"), result)
        assertNull(store.pendingRecord)
    }

    @Test
    fun exchangeFinishesEvenWhenCallerIsCancelled() = runBlocking {
        val store = PersistingStore()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : TokenExchanger {
            override suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult {
                gate.await()
                return TokenResult("at", null, 60)
            }
        }
        val auth = CumulusIdAuth(config, slow, store)
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        val job = launch { auth.completeSignIn("com.infinitum.metatron://callback?code=abc&state=$state") }
        kotlinx.coroutines.yield()
        job.cancel() // activity destroyed mid-exchange
        gate.complete(Unit)
        job.join()
        assertTrue(auth.state.value is AuthState.SignedIn)
        assertEquals("at", store.session?.accessToken)
    }

    @Test
    fun browserUnavailableDropsPendingAndFails() {
        val store = PersistingStore()
        val auth = CumulusIdAuth(config, FakeExchanger(), store)
        auth.beginSignIn(createAccount = false)
        assertTrue(auth.browserUnavailable() is AuthState.Failed)
        assertTrue(auth.state.value is AuthState.Failed)
        assertNull(store.pendingRecord)
    }

    @Test
    fun duplicateRedirectDuringExchangeDoesNotFlashFailed() = runBlocking {
        val store = PersistingStore()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : TokenExchanger {
            override suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult {
                gate.await()
                return TokenResult("at", null, 60)
            }
        }
        val auth = CumulusIdAuth(config, slow, store)
        val state = CumulusIdAuth.parseCallbackQuery(auth.beginSignIn(createAccount = false))["state"]
        val redirect = "com.infinitum.metatron://callback?code=abc&state=$state"
        val first = launch { auth.completeSignIn(redirect) }
        kotlinx.coroutines.yield()
        val second = auth.completeSignIn(redirect)
        assertTrue(second is AuthState.Pending)
        assertTrue(auth.state.value is AuthState.Pending)
        gate.complete(Unit)
        first.join()
        assertTrue(auth.state.value is AuthState.SignedIn)
        // Once the exchange is over, a stray replay with nothing in flight keeps the session.
        assertTrue(auth.completeSignIn(redirect) is AuthState.SignedIn)
    }
}
