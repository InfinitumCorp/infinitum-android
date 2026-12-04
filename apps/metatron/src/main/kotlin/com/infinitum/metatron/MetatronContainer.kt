package com.infinitum.metatron

import android.content.Context
import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.FakeAiClient
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.CumulusSession
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.auth.SessionStore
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
        store = PrefsSessionStore(context),
    )

    val wallet: WalletRepository = FakeWalletRepository()

    val assistant: AiClient = FakeAiClient(latencyMillis = 400L)

    companion object {
        const val REDIRECT_URI = "com.infinitum.metatron://callback"
    }
}

/** App-private SharedPreferences session store. Tokens never leave the device. */
private class PrefsSessionStore(context: Context) : SessionStore {
    private val prefs = context.applicationContext.getSharedPreferences("cumulus_session", Context.MODE_PRIVATE)

    override fun load(): CumulusSession? {
        val token = prefs.getString(KEY_ACCESS, null) ?: return null
        return CumulusSession(
            accessToken = token,
            idToken = prefs.getString(KEY_ID, null),
            email = prefs.getString(KEY_EMAIL, null),
            expiresAtMillis = prefs.getLong(KEY_EXPIRES, 0L),
        )
    }

    override fun save(session: CumulusSession) {
        prefs.edit()
            .putString(KEY_ACCESS, session.accessToken)
            .putString(KEY_ID, session.idToken)
            .putString(KEY_EMAIL, session.email)
            .putLong(KEY_EXPIRES, session.expiresAtMillis)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_ID = "id_token"
        const val KEY_EMAIL = "email"
        const val KEY_EXPIRES = "expires_at"
    }
}
