package com.infinitum.core.persist

import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.CumulusSession
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Remembers which account last used this device. [AndroidOwnerStore] in the apps, in memory in tests. */
interface OwnerStore {
    fun read(): String?
    fun write(owner: String)
    fun clear()
}

/**
 * Runs [onOtherAccount] when someone other than the last account signs in. For per-person answers
 * kept outside [AccountSnapshots], such as consent: a session that expires never goes through the
 * app's sign-out, so without this the next person to sign in would inherit them.
 *
 * The same account signing in again, including the session restored at launch, changes nothing.
 * A session with no stable identity is told apart by its token, so any new sign-in counts as
 * someone else.
 */
class AccountGuard(
    private val store: OwnerStore,
    private val onOtherAccount: () -> Unit,
) {
    /** Call whenever a session is signed in, including the one restored at launch. */
    @Synchronized
    fun signedIn(session: CumulusSession) {
        val account = AccountSnapshots.accountHash(session) ?: tokenHash(session.accessToken)
        val previous = store.read()
        if (previous == account) return
        // Reset before recording the new owner, so a crash in between resets again next time.
        if (previous != null) onOtherAccount()
        store.write(account)
    }

    /** Explicit sign-out: the app has already reset its answers, so there is no owner to remember. */
    @Synchronized
    fun forget() {
        store.clear()
    }

    /** Follows [authState] without a dispatch, so an already signed-in session is checked before this returns. */
    fun bind(authState: Flow<AuthState>, scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined)) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            authState.collect { if (it is AuthState.SignedIn) signedIn(it.session) }
        }
    }

    private fun tokenHash(token: String): String = "token:" + MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
