package com.infinitum.node

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Source of community networks and sharing state. The demo implementation keeps everything in memory. */
interface NodeRepository {
    val networks: StateFlow<List<CommunityNetwork>>
    val sharing: StateFlow<SharingSettings>
    fun rescan()
    fun setSharing(settings: SharingSettings)
}

/** Produces raw Wi-Fi scan results. May throw SecurityException when a permission is missing. */
interface WifiScanSource {
    fun scan(): List<RawScan>
}

/** Scans with WifiManager. Android throttles startScan; when it refuses, the last cached results are returned. */
class AndroidWifiScanSource(context: Context) : WifiScanSource {
    private val wifi: WifiManager? =
        context.applicationContext.getSystemService(WifiManager::class.java)

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun scan(): List<RawScan> {
        val manager = wifi ?: return emptyList()
        if (!manager.isWifiEnabled) return emptyList()
        manager.startScan()
        return manager.scanResults.orEmpty().map {
            RawScan(ssid = it.SSID, frequencyMhz = it.frequency, level = it.level, capabilities = it.capabilities.orEmpty())
        }
    }
}

/**
 * Community networks from a real scan. A scan runs only when [mayScan] is true (Nearby Wi-Fi consent
 * allowed and the Android permission granted); otherwise the list is cleared. Sharing is delegated.
 */
class WifiNodeRepository(
    private val scanner: WifiScanSource,
    private val mayScan: () -> Boolean,
    private val sharingDelegate: NodeRepository,
) : NodeRepository {
    private val networkStore = MutableStateFlow<List<CommunityNetwork>>(emptyList())

    override val networks: StateFlow<List<CommunityNetwork>> = networkStore
    override val sharing: StateFlow<SharingSettings> = sharingDelegate.sharing

    override fun rescan() {
        networkStore.value = if (!mayScan()) {
            emptyList()
        } else {
            try {
                WifiScanRules.toNetworks(scanner.scan())
            } catch (_: RuntimeException) {
                // SecurityException when a permission is missing; some vendor WifiManager builds
                // also throw IllegalStateException or NPE while the radio is switching. Never crash.
                emptyList()
            }
        }
    }

    override fun setSharing(settings: SharingSettings) = sharingDelegate.setSharing(settings)
}

/**
 * Demo networks only. No radio scan runs and nothing is broadcast.
 * [initialSharing] is what the screen starts with; [persist] is called after every change.
 */
class FakeNodeRepository(
    initialSharing: SharingSettings = DEFAULT_SHARING,
    private val persist: (SharingSettings) -> Unit = {},
) : NodeRepository {
    private val networkStore = MutableStateFlow(
        listOf(
            CommunityNetwork("demo-1", "Demo hall A", "5 GHz", -48, secured = true),
            CommunityNetwork("demo-2", "Demo cafe", "2.4 GHz", -63, secured = false),
            CommunityNetwork("demo-3", "Demo lobby", "5 GHz", -74, secured = true),
        ),
    )
    // Restored settings may come from old or damaged storage: keep the limits in range from the start.
    private val sharingStore = MutableStateFlow(clamped(initialSharing))

    override val networks: StateFlow<List<CommunityNetwork>> = networkStore
    override val sharing: StateFlow<SharingSettings> = sharingStore

    override fun rescan() {
        // Demo list is fixed. A real scanner would replace the contents of networkStore here.
    }

    override fun setSharing(settings: SharingSettings) {
        sharingStore.value = clamped(settings)
        persist(sharingStore.value)
    }

    companion object {
        private fun clamped(settings: SharingSettings) = settings.copy(
            maxGuests = NodeRules.clampGuests(settings.maxGuests),
            capMbps = NodeRules.clampCap(settings.capMbps),
        )

        val DEFAULT_SHARING = SharingSettings(enabled = false, maxGuests = 3, capMbps = 20)
    }
}

/** Where sharing settings are kept between launches. Failures fall back to the defaults. */
interface NodeSharingStore {
    fun load(): SharingSettings
    fun save(settings: SharingSettings)
}

/** Keeps sharing settings in app-private SharedPreferences. */
class SharedPrefsNodeSharingStore(context: Context) : NodeSharingStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): SharingSettings = try {
        val d = FakeNodeRepository.DEFAULT_SHARING
        SharingSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, d.enabled),
            maxGuests = prefs.getInt(KEY_GUESTS, d.maxGuests),
            capMbps = prefs.getInt(KEY_CAP, d.capMbps),
        )
    } catch (_: RuntimeException) {
        FakeNodeRepository.DEFAULT_SHARING
    }

    override fun save(settings: SharingSettings) {
        try {
            prefs.edit()
                .putBoolean(KEY_ENABLED, settings.enabled)
                .putInt(KEY_GUESTS, settings.maxGuests)
                .putInt(KEY_CAP, settings.capMbps)
                .apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the settings still hold for this process.
        }
    }

    private companion object {
        const val PREFS = "node_sharing"
        const val KEY_ENABLED = "enabled"
        const val KEY_GUESTS = "max_guests"
        const val KEY_CAP = "cap_mbps"
    }
}

/** Where consent answers are kept between launches. */
interface NodeConsentStore {
    fun load(): NodeAnswers
    fun save(answers: NodeAnswers)

    /** Forgets every stored answer (all scopes back to undecided). Used on sign-out. */
    fun clear() = save(emptyMap())
}

/** Keeps consent answers in app-private SharedPreferences. Failures fall back to "not decided". */
class SharedPrefsNodeConsentStore(context: Context) : NodeConsentStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): NodeAnswers = try {
        NodeScope.entries
            .filter { prefs.contains(it.name) }
            .associateWith { prefs.getBoolean(it.name, false) }
    } catch (_: RuntimeException) {
        emptyMap()
    }

    override fun save(answers: NodeAnswers) {
        try {
            // clear() first: the file holds exactly [answers], like the in-memory store. Merging would
            // keep an old grant for a scope that the new answers leave out.
            prefs.edit().clear().apply {
                answers.forEach { (scope, allowed) -> putBoolean(scope.name, allowed) }
            }.apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the answers still hold for this process.
        }
    }

    override fun clear() {
        try {
            prefs.edit().clear().apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the in-memory answers are still reset.
        }
    }

    private companion object {
        const val PREFS = "node_consent"
    }
}

/**
 * Switches sharing off in [repo] when [answers] no longer allow Share my network. Limits are kept.
 * Called on every consent change so withdrawing consent anywhere takes effect at once.
 */
fun enforceSharingConsent(repo: NodeRepository, answers: NodeAnswers) {
    val current = repo.sharing.value
    val enforced = NodeRules.restoreSharing(current, answers)
    if (enforced != current) repo.setSharing(enforced)
}

/** Holds consent answers as state and writes every change to the store. */
class NodeConsentController(
    private val store: NodeConsentStore,
    /**
     * Called after every change, wherever it was made (Share screen, Settings, consent sheet).
     * The container uses it to switch sharing off at once when Share my network is withdrawn,
     * instead of relying on the Share screen being open.
     */
    private val onChanged: (NodeAnswers) -> Unit = {},
) {
    private val state = MutableStateFlow(store.load())
    val answers: StateFlow<NodeAnswers> = state

    fun setAnswer(scope: NodeScope, allowed: Boolean) {
        state.update { NodeRules.withAnswer(it, scope, allowed) }
        commit()
    }

    fun saveAll(draft: Map<NodeScope, Boolean>) {
        state.value = NodeRules.fromDraft(draft)
        commit()
    }

    fun revokeAll() {
        state.value = NodeRules.revokeAll()
        commit()
    }

    /**
     * Back to undecided for every scope, in memory and in storage. Called on sign-out so the
     * next person to sign in on this device does not inherit these answers. Sharing switches off.
     */
    fun reset() {
        state.value = emptyMap()
        store.clear()
        onChanged(state.value)
    }

    private fun commit() {
        store.save(state.value)
        onChanged(state.value)
    }
}
