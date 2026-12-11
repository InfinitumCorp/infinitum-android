package com.infinitum.gnosis

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountGuard
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidOwnerStore
import com.infinitum.core.persist.AndroidSnapshotStore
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

    private val breachConsentStore: BreachConsentStore = SharedPrefsBreachConsentStore(context)

    /** Breach-lookup consent. Loaded from app-private storage and written on every change. */
    val breachConsent: MutableStateFlow<Boolean> = MutableStateFlow(breachConsentStore.load())

    fun setBreachConsent(granted: Boolean) {
        breachConsent.value = granted
        breachConsentStore.save(granted)
    }

    /** Asks consent again when a different account signs in, even if the last one never signed out. */
    private val consentOwner = AccountGuard(AndroidOwnerStore(context)) { setBreachConsent(false) }
        .apply { bind(auth.state) }

    /** Keeps finding statuses across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { FindingSnapshot.encode(exposure.findings.value) },
        restore = { exposure.restore(FindingSnapshot.decode(it)) },
        reset = exposure::reset,
    ).apply { bind(auth.state, exposure.findings) }

    /**
     * Signs out and resets this device's consent answers to undecided, so the next person who
     * signs in here starts from "off" and is asked again instead of inheriting these answers.
     * Finding statuses are deleted too, saved and in memory.
     */
    fun signOut() {
        setBreachConsent(false)
        consentOwner.forget()
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: GnosisContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): GnosisContainer =
            instance ?: synchronized(this) {
                instance ?: GnosisContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.gnosis://callback"
    }
}
