package com.infinitum.veil

import android.content.Context
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient

/** Hand-wired dependency graph for Veil. No analytics in this app by design. */
class VeilContainer(context: Context) {

    val auth: CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = BuildConfig.CUMULUS_ISSUER,
            clientId = BuildConfig.CUMULUS_CLIENT_ID,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = "veil_session"),
    )

    /** In-memory only: history is not written to disk. */
    val history: VeilHistory = VeilHistory()

    companion object {
        const val REDIRECT_URI = "com.infinitum.veil://callback"
    }
}
