package com.infinitum.gnosis

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import kotlinx.coroutines.flow.MutableStateFlow

/** Hand-wired dependency graph for Gnosis. Demo findings only. */
class GnosisContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = GnosisAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = GnosisAuthWiring.SESSION_PREFS),
    )

    val exposure: GnosisRepository = FakeGnosisRepository()

    /** Breach-lookup consent. In memory only: it resets when the process ends. */
    val breachConsent: MutableStateFlow<Boolean> = MutableStateFlow(false)

    companion object {
        const val REDIRECT_URI = "com.infinitum.gnosis://callback"
    }
}
