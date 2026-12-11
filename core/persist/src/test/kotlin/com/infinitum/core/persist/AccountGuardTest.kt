package com.infinitum.core.persist

import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.CumulusSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.plus
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountGuardTest {

    private class MemoryOwnerStore(var owner: String? = null) : OwnerStore {
        override fun read(): String? = owner
        override fun write(owner: String) {
            this.owner = owner
        }
        override fun clear() {
            owner = null
        }
    }

    private val store = MemoryOwnerStore()
    private var resets = 0
    private val guard = AccountGuard(store) { resets++ }

    private fun session(email: String?, token: String = "token") =
        CumulusSession(accessToken = token, idToken = null, email = email, expiresAtMillis = Long.MAX_VALUE)

    @Test
    fun theFirstAccountKeepsWhatIsThere() {
        guard.signedIn(session("a@example.com"))
        assertEquals(0, resets)
    }

    @Test
    fun theSameAccountSigningInAgainKeepsWhatIsThere() {
        guard.signedIn(session("a@example.com", token = "one"))
        guard.signedIn(session("a@example.com", token = "two"))
        assertEquals(0, resets)
    }

    @Test
    fun anotherAccountResets() {
        guard.signedIn(session("a@example.com"))
        guard.signedIn(session("b@example.com"))
        assertEquals(1, resets)
    }

    @Test
    fun theOwnerIsRememberedByANewProcess() {
        guard.signedIn(session("a@example.com"))
        AccountGuard(store) { resets++ }.signedIn(session("b@example.com"))
        assertEquals(1, resets)
    }

    @Test
    fun aSessionWithNoIdentityIsTheSameOnlyWhileItsTokenIs() {
        guard.signedIn(session(null, token = "one"))
        guard.signedIn(session(null, token = "one"))
        assertEquals(0, resets)
        guard.signedIn(session(null, token = "two"))
        assertEquals(1, resets)
    }

    @Test
    fun afterForgetTheNextAccountStartsAsTheFirst() {
        guard.signedIn(session("a@example.com"))
        guard.forget()
        guard.signedIn(session("b@example.com"))
        assertEquals(0, resets)
    }

    @Test
    fun theRawIdentityAndTokenAreNeverStored() {
        guard.signedIn(session("a@example.com", token = "secret-token"))
        assertEquals(false, store.owner!!.contains("example"))
        guard.signedIn(session(null, token = "secret-token"))
        assertEquals(false, store.owner!!.contains("secret-token"))
    }

    @Test
    fun bindChecksEverySignIn() = runTest {
        val auth = MutableStateFlow<AuthState>(AuthState.SignedIn(session("a@example.com")))
        guard.bind(auth, backgroundScope.plus(UnconfinedTestDispatcher(testScheduler)))
        auth.value = AuthState.SignedOut
        auth.value = AuthState.SignedIn(session("b@example.com"))
        assertEquals(1, resets)
    }
}
