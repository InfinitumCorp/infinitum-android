package com.infinitum.hrvst

import android.content.Context
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient

/**
 * Hand-wired dependency graph for HRVST. No analytics: HRVST is excluded from Amplitude by
 * Infinitum's analytics rules, so this container has no analytics client at all.
 */
class HrvstContainer(context: Context) {

    val auth: CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = BuildConfig.CUMULUS_ISSUER,
            clientId = BuildConfig.CUMULUS_CLIENT_ID,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = "hrvst_session"),
    )

    val captures: CaptureRepository = FakeCaptureRepository()

    val consent: HrvstConsentController = HrvstConsentController(SharedPrefsHrvstConsentStore(context))

    companion object {
        const val REDIRECT_URI = "com.infinitum.hrvst://callback"
    }
}
