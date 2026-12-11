package com.infinitum.core.persist

import android.content.Context

/** App-private SharedPreferences [OwnerStore]. Holds only a one-way hash, never the identity itself. */
class AndroidOwnerStore(context: Context, prefsName: String = DEFAULT_PREFS) : OwnerStore {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun read(): String? = try {
        prefs.getString(KEY_OWNER, null)
    } catch (_: ClassCastException) {
        // Damaged: an owner that matches nobody, so the answers are reset and not handed on.
        ""
    }

    override fun write(owner: String) {
        prefs.edit().putString(KEY_OWNER, owner).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DEFAULT_PREFS = "account_owner"
        private const val KEY_OWNER = "owner"
    }
}
