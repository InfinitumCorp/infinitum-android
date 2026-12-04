package com.infinitum.metatron

import android.content.Context
import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.FakeAiClient
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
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

    val auth: CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = BuildConfig.CUMULUS_ISSUER,
            clientId = BuildConfig.CUMULUS_CLIENT_ID,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        // Same "cumulus_session" prefs file as before, so existing signed-in sessions survive the move.
        store = AndroidSessionStore(context, prefsName = "cumulus_session"),
    )

    val wallet: WalletRepository = FakeWalletRepository()

    val assistant: AiClient = FakeAiClient(latencyMillis = 400L)

    companion object {
        const val REDIRECT_URI = "com.infinitum.metatron://callback"
    }
}
