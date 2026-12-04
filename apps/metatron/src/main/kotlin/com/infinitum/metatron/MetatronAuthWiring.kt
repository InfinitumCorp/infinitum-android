package com.infinitum.metatron

import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.SessionStore
import com.infinitum.core.auth.TokenExchanger

/**
 * Pure wiring for Metatron's Cumulus ID sign-in. Kept free of Android types so the restore,
 * expiry and sign-out behaviour can be unit tested on the JVM. [MetatronContainer] calls this
 * with the real HTTP exchanger and the app-private session store.
 */
object MetatronAuthWiring {

    /** Same prefs file as before, so existing signed-in sessions survive the move. */
    const val SESSION_PREFS = "cumulus_session"

    const val REDIRECT_URI = "com.infinitum.metatron://callback"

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
