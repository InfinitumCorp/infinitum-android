package com.infinitum.eidetic

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountGuard
import com.infinitum.core.persist.AndroidOwnerStore

/** Hand-wired dependency graph for Eidetic. Demo facts only; consent is stored on the device. */
class EideticContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = EideticAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = EideticAuthWiring.SESSION_PREFS),
    )

    val identity: EideticRepository = FakeEideticRepository()

    val consent: ConsentController = ConsentController(SharedPrefsConsentStore(context))

    /** Asks consent again when a different account signs in, even if the last one never signed out. */
    private val consentOwner = AccountGuard(AndroidOwnerStore(context), consent::reset)
        .apply { bind(auth.state) }

    /**
     * Signs out and resets this device's consent answers to undecided, so the next person who
     * signs in here starts from "off" and is asked again instead of inheriting these answers.
     */
    fun signOut() {
        consent.reset()
        consentOwner.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: EideticContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): EideticContainer =
            instance ?: synchronized(this) {
                instance ?: EideticContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.eidetic://callback"
    }
}
