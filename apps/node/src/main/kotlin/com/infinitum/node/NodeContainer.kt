package com.infinitum.node

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountGuard
import com.infinitum.core.persist.AndroidOwnerStore

/** Hand-wired dependency graph for Node. Demo networks only; consent is stored on the device. */
class NodeContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = NodeAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = NodeAuthWiring.SESSION_PREFS),
    )

    // Any consent change re-checks sharing, so withdrawing Share my network anywhere switches it off.
    val consent: NodeConsentController = NodeConsentController(SharedPrefsNodeConsentStore(context)) { answers ->
        enforceSharingConsent(sharingDelegate, answers)
    }

    private val sharingStore = SharedPrefsNodeSharingStore(context)

    // Saved "sharing on" is restored only while Share my network consent is still allowed.
    private val sharingDelegate: NodeRepository = FakeNodeRepository(
        initialSharing = NodeRules.restoreSharing(sharingStore.load(), consent.answers.value),
        persist = sharingStore::save,
    )

    // Real Wi-Fi scan. Runs only after Nearby Wi-Fi consent and the Android scan permission.
    val network: NodeRepository = WifiNodeRepository(
        scanner = AndroidWifiScanSource(context),
        mayScan = {
            NodePermissions.scanReady(Build.VERSION.SDK_INT, grantedScanPermissions(context), consent.answers.value)
        },
        sharingDelegate = sharingDelegate,
    )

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
        private var instance: NodeContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): NodeContainer =
            instance ?: synchronized(this) {
                instance ?: NodeContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.node://callback"

        private fun grantedScanPermissions(context: Context): Set<String> =
            NodePermissions.scanPermissions(Build.VERSION.SDK_INT)
                .filter { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
                .toSet()
    }
}
