package com.infinitum.spectre

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidSnapshotStore

/** Hand-wired dependency graph for Spectre. Demo CRM data only. */
class SpectreContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = SpectreAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = SpectreAuthWiring.SESSION_PREFS),
    )

    val crm: SpectreRepository = FakeSpectreRepository()

    /** Keeps leads across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { SpectreSnapshot.encode(crm.leads.value) },
        restore = { crm.restore(SpectreSnapshot.decode(it)) },
        reset = crm::reset,
    ).apply { bind(auth.state, crm.leads) }

    /**
     * Signs out and deletes every lead added or edited, saved and in memory, so the next person to
     * sign in on this device cannot read them.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: SpectreContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): SpectreContainer =
            instance ?: synchronized(this) {
                instance ?: SpectreContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.spectre://callback"
    }
}
