package com.infinitum.cumulus

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidSnapshotStore

/** Hand-wired dependency graph for CUMULUS. No DI framework, so the app stays small to audit. */
class CumulusContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = CumulusAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = CumulusAuthWiring.SESSION_PREFS),
    )

    val drive: DriveLibrary = DriveLibrary()

    val mail: MailLibrary = MailLibrary()

    /** Keeps files and mail across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { CumulusSnapshot.encode(drive, mail) },
        restore = { CumulusSnapshot.restore(it, drive, mail) },
        reset = {
            drive.reset()
            mail.reset()
        },
    ).apply { bind(auth.state, drive.items, drive.activity, mail.messages, mail.sent) }

    /**
     * Signs out and deletes every file change and sent mail, saved or in memory, so the next person
     * to sign in on this device does not see them.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: CumulusContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): CumulusContainer =
            instance ?: synchronized(this) {
                instance ?: CumulusContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.cumulus://callback"
    }
}
