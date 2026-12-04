package com.infinitum.firmwallet

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.wallet.FakeWalletRepository
import com.infinitum.core.wallet.WalletRepository

/** Hand-wired dependency graph for FirmWallet. Demo data only; no chain backend yet. */
class FirmWalletContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = BuildConfig.CUMULUS_ISSUER,
            clientId = BuildConfig.CUMULUS_CLIENT_ID,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = "firmwallet_session"),
    )

    val wallet: WalletRepository = FakeWalletRepository()

    val watchlist: TokenWatchlist = TokenWatchlist(listOf("ETH", "USDC", "SOL"))

    companion object {
        const val REDIRECT_URI = "com.infinitum.firmwallet://callback"
    }
}
