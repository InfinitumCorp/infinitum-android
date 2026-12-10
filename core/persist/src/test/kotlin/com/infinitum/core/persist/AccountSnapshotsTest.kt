package com.infinitum.core.persist

import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.CumulusSession
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountSnapshotsTest {

    private class MemoryStore : SnapshotStore {
        var saved: Snapshot? = null
        override fun read() = saved
        override fun write(snapshot: Snapshot) { saved = snapshot }
        override fun clear() { saved = null }
    }

    /** Stands in for one app process: fresh data each time, over a store that survives. */
    private class App(store: SnapshotStore) {
        val data = MutableStateFlow(START)
        val snapshots = AccountSnapshots(
            store = store,
            capture = { data.value },
            restore = { require(it != "damaged"); data.value = it },
            reset = { data.value = START },
        )
    }

    private fun session(sub: String?, email: String? = null): CumulusSession {
        val idToken = sub?.let {
            val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"$it"}""".toByteArray())
            "h.$payload.s"
        }
        return CumulusSession("token", idToken, email, Long.MAX_VALUE)
    }

    @Test
    fun sameAccountGetsItsDataBackAfterProcessDeath() {
        val store = MemoryStore()
        App(store).apply {
            snapshots.signedIn(session("alice"))
            data.value = "alice's work"
            snapshots.save()
        }
        val next = App(store)
        next.snapshots.signedIn(session("alice"))
        assertEquals("alice's work", next.data.value)
    }

    @Test
    fun anotherAccountNeverSeesItAndItIsDeleted() {
        val store = MemoryStore()
        val app = App(store)
        app.snapshots.signedIn(session("alice"))
        app.data.value = "alice's work"
        app.snapshots.save()

        app.snapshots.signedIn(session("bob"))

        assertEquals(START, app.data.value)
        assertNull(store.saved)
    }

    @Test
    fun signOutDeletesTheDataAndStopsSaving() {
        val store = MemoryStore()
        val app = App(store)
        app.snapshots.signedIn(session("alice"))
        app.data.value = "alice's work"
        app.snapshots.save()

        app.snapshots.forget()
        app.data.value = "typed while signed out"
        app.snapshots.save()

        assertNull(store.saved)
    }

    @Test
    fun nothingIsSavedBeforeSignIn() {
        val store = MemoryStore()
        App(store).snapshots.save()
        assertNull(store.saved)
    }

    @Test
    fun aRepeatSignInOfTheSameAccountKeepsUnsavedMemory() {
        val app = App(MemoryStore())
        app.snapshots.signedIn(session("alice"))
        app.data.value = "newer"
        app.snapshots.signedIn(session("alice"))
        assertEquals("newer", app.data.value)
    }

    @Test
    fun damagedDataStartsCleanAndLaterChangesAreSaved() {
        val store = MemoryStore()
        store.saved = Snapshot(AccountSnapshots.accountHash(session("alice"))!!, "damaged")
        val app = App(store)

        app.snapshots.signedIn(session("alice"))
        assertEquals(START, app.data.value)
        assertNull(store.saved)

        app.data.value = "fresh"
        app.snapshots.save()
        assertEquals("fresh", store.saved?.data)
    }

    @Test
    fun aSessionWithNoIdentityIsNeverSaved() {
        val store = MemoryStore()
        val app = App(store)
        app.snapshots.signedIn(session(sub = null))
        app.data.value = "anonymous"
        app.snapshots.save()
        assertNull(store.saved)
    }

    @Test
    fun accountIsKeyedBySubjectThenEmailAndNeverStoredInClear() {
        val bySub = AccountSnapshots.accountHash(session("alice", "a@example.com"))!!
        assertEquals(bySub, AccountSnapshots.accountHash(session("alice", "changed@example.com")))
        val byEmail = AccountSnapshots.accountHash(session(null, "A@Example.com"))!!
        assertEquals(byEmail, AccountSnapshots.accountHash(session(null, "a@example.com ")))
        assertNotEquals(bySub, byEmail)
        assertEquals(64, byEmail.length)
    }

    @Test
    fun bindRestoresImmediatelyAndSavesEachChange() {
        val store = MemoryStore()
        store.saved = Snapshot(AccountSnapshots.accountHash(session("alice"))!!, "from disk")
        val app = App(store)
        val auth = MutableStateFlow<AuthState>(AuthState.SignedIn(session("alice")))
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())

        app.snapshots.bind(auth, app.data, scope = scope)
        assertEquals("from disk", app.data.value)

        app.data.value = "edited"
        assertEquals("edited", store.saved?.data)

        // An expired session shows the sign-in screen but must not delete anything.
        auth.value = AuthState.SignedOut
        assertEquals("edited", store.saved?.data)
        scope.cancel()
    }

    private companion object {
        const val START = "starting data"
    }
}
