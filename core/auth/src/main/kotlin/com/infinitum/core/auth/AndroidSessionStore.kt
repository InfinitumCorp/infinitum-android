package com.infinitum.core.auth

import android.annotation.SuppressLint
import android.content.Context

/**
 * App-private SharedPreferences session store for Cumulus ID sessions.
 * Tokens stay in the app sandbox (MODE_PRIVATE), are never logged and are never sent to analytics.
 * Each app passes its own [prefsName] so sessions do not leak between Infinitum apps on one device.
 */
class AndroidSessionStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS,
) : SessionStore {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    // A value stored under a key with another type (an older build, a damaged file) makes the typed
    // getters throw ClassCastException. That used to escape the auth constructor and crash every
    // launch; now the unreadable session is dropped and the person is simply signed out.
    override fun load(): CumulusSession? = try {
        prefs.getString(KEY_ACCESS, null)?.let { token ->
            CumulusSession(
                accessToken = token,
                idToken = prefs.getString(KEY_ID, null),
                email = prefs.getString(KEY_EMAIL, null),
                expiresAtMillis = prefs.getLong(KEY_EXPIRES, 0L),
            )
        }
    } catch (_: ClassCastException) {
        clear()
        null
    }

    override fun save(session: CumulusSession) {
        prefs.edit()
            .putString(KEY_ACCESS, session.accessToken)
            .putString(KEY_ID, session.idToken)
            .putString(KEY_EMAIL, session.email)
            .putLong(KEY_EXPIRES, session.expiresAtMillis)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    // commit(), not apply(): the process can be killed right after the Custom Tab opens.
    @SuppressLint("ApplySharedPref")
    override fun savePending(pending: PendingAuthorization) {
        prefs.edit()
            .putString(KEY_PENDING_STATE, pending.state)
            .putString(KEY_PENDING_VERIFIER, pending.verifier)
            .putLong(KEY_PENDING_AT, pending.createdAtMillis)
            .commit()
    }

    override fun loadPending(): PendingAuthorization? = try {
        val state = prefs.getString(KEY_PENDING_STATE, null)
        val verifier = prefs.getString(KEY_PENDING_VERIFIER, null)
        if (state == null || verifier == null) {
            null
        } else {
            PendingAuthorization(state, verifier, prefs.getLong(KEY_PENDING_AT, 0L))
        }
    } catch (_: ClassCastException) {
        clearPending()
        null
    }

    override fun clearPending() {
        prefs.edit()
            .remove(KEY_PENDING_STATE)
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_AT)
            .apply()
    }

    companion object {
        const val DEFAULT_PREFS = "cumulus_session"
        private const val KEY_ACCESS = "access_token"
        private const val KEY_ID = "id_token"
        private const val KEY_EMAIL = "email"
        private const val KEY_EXPIRES = "expires_at"
        private const val KEY_PENDING_STATE = "pending_state"
        private const val KEY_PENDING_VERIFIER = "pending_verifier"
        private const val KEY_PENDING_AT = "pending_created_at"
    }
}
