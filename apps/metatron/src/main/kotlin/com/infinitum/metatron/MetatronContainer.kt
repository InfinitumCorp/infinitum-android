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

    companion object {
        const val REDIRECT_URI = MetatronAuthWiring.REDIRECT_URI
    }
}
