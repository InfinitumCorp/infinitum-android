package com.infinitum.veil

import android.content.Context
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient

/** Hand-wired dependency graph for Veil. No analytics in this app by design. */
class VeilContainer(context: Context) {

    val auth: CumulusIdAuth = VeilAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = VeilAuthWiring.SESSION_PREFS),
    )

    /** In-memory only: history is not written to disk. */
    val history: VeilHistory = VeilHistory()

    private val cleaner = VeilSessionCleaner(history, VeilWebData::wipe)

    init {
        // The container is built once per process: clear cookies and site storage a killed
        // previous process could not wipe.
        cleaner.onProcessStart()
    }

    /**
     * Signs out and forgets the browsing history, cookies and site storage, so the next person on
     * this device never sees them.
     */
    fun signOut() {
        cleaner.onSignOut()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: VeilContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): VeilContainer =
            instance ?: synchronized(this) {
                instance ?: VeilContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.veil://callback"
    }
}
