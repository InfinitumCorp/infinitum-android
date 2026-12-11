package com.infinitum.scalvs

import android.content.Context
import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.FakeAiClient
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidSnapshotStore

/** Hand-wired dependency graph for SCALVS. No DI framework, so the app stays small to audit. */
class ScalvsContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = ScalvsAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = ScalvsAuthWiring.SESSION_PREFS),
    )

    val fleet: AgentFleet = AgentFleet()

    val assistant: AiClient = FakeAiClient(latencyMillis = 400L)

    /** Keeps pauses, decisions and activity across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { FleetSnapshot.encode(fleet) },
        restore = { FleetSnapshot.restore(it, fleet) },
        reset = fleet::reset,
    ).apply { bind(auth.state, fleet.agents, fleet.approvals, fleet.activity) }

    /**
     * Signs out and deletes the fleet changes, saved and in memory, so the next person to sign in
     * on this device cannot see the last person's decisions and activity.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: ScalvsContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): ScalvsContainer =
            instance ?: synchronized(this) {
                instance ?: ScalvsContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.scalvs://callback"
    }
}
