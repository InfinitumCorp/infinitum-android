package com.infinitum.firmwallet

import android.content.Context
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

/** Hand-wired dependency graph for FirmWallet. Demo data only; no chain backend yet. */
class FirmWalletContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = FirmWalletAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = FirmWalletAuthWiring.SESSION_PREFS),
    )

    val wallet: WalletRepository = FakeWalletRepository()

    val watchlist: TokenWatchlist = TokenWatchlist(listOf("ETH", "USDC", "SOL"))

    /** Keeps the watchlist across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { WatchlistSnapshot.encode(watchlist) },
        restore = { WatchlistSnapshot.restore(it, watchlist) },
        reset = watchlist::reset,
    ).apply { bind(auth.state, watchlist.revision) }

    /**
     * Signs out and deletes the watchlist, saved and in memory, so the next person to sign in on
     * this device does not see the last person's tokens.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: FirmWalletContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): FirmWalletContainer =
            instance ?: synchronized(this) {
                instance ?: FirmWalletContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.firmwallet://callback"
    }
}
