package com.infinitum.throne

import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.CumulusSession
import com.infinitum.core.auth.SessionStore
import com.infinitum.core.auth.TokenExchanger
import com.infinitum.core.auth.TokenResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThroneAuthWiringTest {

    private val now = 1_000_000L

    private class MemoryStore(var session: CumulusSession? = null) : SessionStore {
        override fun load() = session
        override fun save(session: CumulusSession) { this.session = session }
        override fun clear() { session = null }
    }

    private object NoExchange : TokenExchanger {
        override suspend fun exchange(config: CumulusIdConfig, code: String, verifier: String): TokenResult =
            error("token exchange is not expected in restore tests")
    }

    private fun session(expiresAt: Long) = CumulusSession(
        accessToken = "access-token-for-test",
        idToken = null,
        email = null,
        expiresAtMillis = expiresAt,
    )

    private fun authWith(store: SessionStore) = ThroneAuthWiring.create(
        issuer = "https://id.cumuluscloud.app",
        clientId = "throne-android",
        exchanger = NoExchange,
        store = store,
        clock = { now },
    )

    @Test
    fun storedSessionThatIsStillValidRestoresSignedIn() {
        val auth = authWith(MemoryStore(session(expiresAt = now + 60_000)))
        assertTrue(auth.state.value is AuthState.SignedIn)
        assertTrue(auth.isSignedIn())
    }

    @Test
    fun expiredStoredSessionStartsSignedOutButIsNotDeleted() {
        val store = MemoryStore(session(expiresAt = now - 1))
        val auth = authWith(store)
        assertEquals(AuthState.SignedOut, auth.state.value)
        assertFalse(auth.isSignedIn())
        // Restore only decides the starting state; the stored value is left alone.
        assertNotNull(store.load())
    }

    @Test
    fun emptyStoreStartsSignedOut() {
        assertEquals(AuthState.SignedOut, authWith(MemoryStore()).state.value)
    }

    @Test
    fun signOutClearsThePersistedSessionForThisApp() {
        val store = MemoryStore(session(expiresAt = now + 60_000))
        val auth = authWith(store)
        auth.signOut()
        assertEquals(AuthState.SignedOut, auth.state.value)
        assertNull(store.load())
    }

    @Test
    fun buildConfigUsesThronesOwnClientIdNotNodes() {
        // Regression: the build once shipped Node's `node-android` client id by copy-paste,
        // so Throne's redirect was matched against another app's OAuth registration.
        assertEquals("throne-android", BuildConfig.CUMULUS_CLIENT_ID)
    }

    @Test
    fun beginSignInUsesThisAppRedirect() {
        val url = authWith(MemoryStore()).beginSignIn(createAccount = true)
        assertTrue(url.startsWith("https://id.cumuluscloud.app/oauth/authorize?"))
        assertTrue(url.contains("screen_hint=signup"))
        assertTrue(url.contains("code_challenge_method=S256"))
    }

    @Test
    fun sessionPrefsNameStaysAsBefore() {
        // Changing this would orphan sessions that users already have on their devices.
        assertEquals("throne_session", ThroneAuthWiring.SESSION_PREFS)
    }

    @Test
    fun redirectUriMatchesManifestScheme() {
        assertEquals("com.infinitum.throne://callback", ThroneAuthWiring.REDIRECT_URI)
        assertEquals(ThroneAuthWiring.REDIRECT_URI, ThroneContainer.REDIRECT_URI)
    }
}
