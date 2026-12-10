package com.infinitum.throne

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient

/** Hand-wired dependency graph for the THRONE][OS test components. */
class ThroneContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = ThroneAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = ThroneAuthWiring.SESSION_PREFS),
    )

    val settings: ThroneSettingsStore = ThroneSettingsStore(context)

    companion object {
        @Volatile
        private var instance: ThroneContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): ThroneContainer =
            instance ?: synchronized(this) {
                instance ?: ThroneContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.throne://callback"
    }
}
