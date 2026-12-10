package com.infinitum.core.persist

import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.CumulusSession
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** One saved copy of an app's user data, tagged with a hash of the account that owns it. */
data class Snapshot(val owner: String, val data: String)

/** Where the snapshot lives. [AndroidSnapshotStore] in the apps, in memory in tests. */
interface SnapshotStore {
    fun read(): Snapshot?
    fun write(snapshot: Snapshot)
    fun clear()
}

/**
 * Keeps what a signed-in person creates in an app across process death, scoped to their Cumulus ID.
 *
 * - Data is restored only for the account that saved it. A different account starts from the
 *   app's starting data, and the other account's snapshot is deleted.
 * - A session that merely expired keeps the snapshot, so the same person gets their data back.
 * - [forget] (explicit sign-out) deletes it.
 * - A session with no stable identity is never saved.
 *
 * [capture] serialises the current data, [restore] replaces it from such a string (it must throw
 * without changing anything when the string is unreadable), and [reset] goes back to the starting data.
 */
class AccountSnapshots(
    private val store: SnapshotStore,
    private val capture: () -> String,
    private val restore: (String) -> Unit,
    private val reset: () -> Unit,
) {
    /** Hash of the account whose data is in memory; null means nothing may be written. */
    private var owner: String? = null

    /** Call whenever a session is signed in, including the one restored at launch. */
    @Synchronized
    fun signedIn(session: CumulusSession) {
        val account = accountHash(session)
        if (account != null && account == owner) return
        // Cleared first, so changes made while swapping data are not written under either account.
        owner = null
        reset()
        if (account == null) return
        val saved = store.read()
        if (saved != null) {
            if (saved.owner != account) {
                store.clear()
            } else {
                try {
                    restore(saved.data)
                } catch (_: Exception) {
                    // Damaged or written by an incompatible build: start clean rather than crash on every launch.
                    store.clear()
                    reset()
                }
            }
        }
        owner = account
    }

    /** Writes the current data for the signed-in account. No-op when nobody is signed in. */
    @Synchronized
    fun save() {
        val account = owner ?: return
        store.write(Snapshot(account, capture()))
    }

    /** Explicit sign-out: deletes the saved data and puts memory back to the starting data. */
    @Synchronized
    fun forget() {
        owner = null
        store.clear()
        reset()
    }

    /**
     * Follows [authState] and saves after every emission of [changes]. Both are collected without a
     * dispatch, so the restore happens before this returns for an already signed-in session, and
     * each change is saved before the call that made it returns.
     */
    fun bind(
        authState: Flow<AuthState>,
        vararg changes: Flow<*>,
        scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
    ) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            authState.collect { if (it is AuthState.SignedIn) signedIn(it.session) }
        }
        changes.forEach { flow ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { save() } }
        }
    }

    companion object {
        /**
         * A one-way hash of the id token's `sub` claim, or of the email when there is no subject.
         * Used only to tell accounts apart on this device; the token is not verified here.
         */
        fun accountHash(session: CumulusSession): String? {
            val identity = session.idToken?.let(::subjectOf)?.let { "sub:$it" }
                ?: session.email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { "email:$it" }
                ?: return null
            return MessageDigest.getInstance("SHA-256")
                .digest(identity.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        private fun subjectOf(idToken: String): String? = runCatching {
            val payload = idToken.split('.')[1]
            val json = JSONObject(String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8))
            (json.opt("sub") as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
