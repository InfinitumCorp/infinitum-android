package com.infinitum.metatron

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
import com.infinitum.core.wallet.FakeWalletRepository
import com.infinitum.core.wallet.WalletRepository

/** Hand-wired dependency graph for Metatron. No DI framework, so the app stays small to audit. */
class MetatronContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = MetatronAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = MetatronAuthWiring.SESSION_PREFS),
    )

    val wallet: WalletRepository = FakeWalletRepository()

    val assistant: AiClient = FakeAiClient(latencyMillis = 400L)

    /** Idle/background lock; process-wide so activity recreation cannot reset its clock. */
    val lockGuard = MetatronLockGuard()

    val commandCenter = MetatronCommandCenter()

    /** Keeps command states across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = commandCenter::encode,
        restore = commandCenter::restore,
        reset = commandCenter::reset,
    ).apply { bind(auth.state, commandCenter.commands) }

    /**
     * Explicit sign-out: also deletes the command states, saved and in memory. The idle lock calls
     * [CumulusIdAuth.signOut] directly, so the same person gets them back after signing in again.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: MetatronContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): MetatronContainer =
            instance ?: synchronized(this) {
                instance ?: MetatronContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = MetatronAuthWiring.REDIRECT_URI
    }
}
