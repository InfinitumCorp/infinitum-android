package com.infinitum.hrvst

import android.content.Context
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountGuard
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidOwnerStore
import com.infinitum.core.persist.AndroidSnapshotStore

/**
 * Hand-wired dependency graph for HRVST. No analytics: HRVST is excluded from Amplitude by
 * Infinitum's analytics rules, so this container has no analytics client at all.
 */
class HrvstContainer(context: Context) {

    val auth: CumulusIdAuth = HrvstAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = HrvstAuthWiring.SESSION_PREFS),
    )

    val captures: CaptureRepository = FakeCaptureRepository()

    val consent: HrvstConsentController = HrvstConsentController(SharedPrefsHrvstConsentStore(context))

    /** Asks consent again when a different account signs in, even if the last one never signed out. */
    private val consentOwner = AccountGuard(AndroidOwnerStore(context), consent::reset)
        .apply { bind(auth.state) }

    /** Keeps captures and review decisions across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { CaptureSnapshot.encode(captures.captures.value) },
        restore = { captures.restore(CaptureSnapshot.decode(it)) },
        reset = captures::reset,
    ).apply { bind(auth.state, captures.captures) }

    /**
     * Signs out and resets this device's consent answers to undecided, so the next person who
     * signs in here starts from "off" and is asked again instead of inheriting these answers.
     * Captures and review decisions are deleted too, saved and in memory.
     */
    fun signOut() {
        consent.reset()
        consentOwner.forget()
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: HrvstContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): HrvstContainer =
            instance ?: synchronized(this) {
                instance ?: HrvstContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.hrvst://callback"
    }
}
