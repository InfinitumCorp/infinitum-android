package com.infinitum.node

import android.content.Context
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
    private val sharingStore = MutableStateFlow(initialSharing)

    override val networks: StateFlow<List<CommunityNetwork>> = networkStore
    override val sharing: StateFlow<SharingSettings> = sharingStore

    override fun rescan() {
        // Demo list is fixed. A real scanner would replace the contents of networkStore here.
    }

    override fun setSharing(settings: SharingSettings) {
        sharingStore.value = settings.copy(
            maxGuests = NodeRules.clampGuests(settings.maxGuests),
            capMbps = NodeRules.clampCap(settings.capMbps),
        )
        persist(sharingStore.value)
    }

    companion object {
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
            prefs.edit().apply {
                answers.forEach { (scope, allowed) -> putBoolean(scope.name, allowed) }
            }.apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the answers still hold for this process.
        }
    }

    private companion object {
        const val PREFS = "node_consent"
    }
}

/** Holds consent answers as state and writes every change to the store. */
class NodeConsentController(private val store: NodeConsentStore) {
    private val state = MutableStateFlow(store.load())
    val answers: StateFlow<NodeAnswers> = state

    fun setAnswer(scope: NodeScope, allowed: Boolean) {
        state.update { NodeRules.withAnswer(it, scope, allowed) }
        store.save(state.value)
    }

    fun saveAll(draft: Map<NodeScope, Boolean>) {
        state.value = NodeRules.fromDraft(draft)
        store.save(state.value)
    }

    fun revokeAll() {
        state.value = NodeRules.revokeAll()
        store.save(state.value)
    }
}
