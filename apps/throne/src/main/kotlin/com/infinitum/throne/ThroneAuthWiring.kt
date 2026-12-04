package com.infinitum.throne

import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.SessionStore
import com.infinitum.core.auth.TokenExchanger

/**
 * Pure wiring for Throne's Cumulus ID sign-in. Free of Android types so restore, expiry and
 * sign-out can be unit tested on the JVM. [ThroneContainer] calls this with the real exchanger
 * and the app-private session store.
 */
object ThroneAuthWiring {

    /** Same prefs file as before, so existing signed-in sessions survive. */
    const val SESSION_PREFS = "throne_session"

    const val REDIRECT_URI = "com.infinitum.throne://callback"

    fun create(
        issuer: String,
        clientId: String,
        exchanger: TokenExchanger,
        store: SessionStore,
        clock: () -> Long = System::currentTimeMillis,
    ): CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = issuer,
            clientId = clientId,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = exchanger,
        store = store,
        clock = clock,
    )
}
