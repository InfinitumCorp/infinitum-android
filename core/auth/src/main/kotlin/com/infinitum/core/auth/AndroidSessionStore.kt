package com.infinitum.core.auth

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

    override fun load(): CumulusSession? {
        val token = prefs.getString(KEY_ACCESS, null) ?: return null
        return CumulusSession(
            accessToken = token,
            idToken = prefs.getString(KEY_ID, null),
            email = prefs.getString(KEY_EMAIL, null),
            expiresAtMillis = prefs.getLong(KEY_EXPIRES, 0L),
        )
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

    companion object {
        const val DEFAULT_PREFS = "cumulus_session"
        private const val KEY_ACCESS = "access_token"
        private const val KEY_ID = "id_token"
        private const val KEY_EMAIL = "email"
        private const val KEY_EXPIRES = "expires_at"
    }
}
