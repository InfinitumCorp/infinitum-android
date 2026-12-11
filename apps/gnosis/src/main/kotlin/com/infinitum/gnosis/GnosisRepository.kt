package com.infinitum.gnosis

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Exposure findings source. The demo implementation keeps everything in memory on the device. */
interface GnosisRepository {
    val findings: StateFlow<List<Finding>>
    fun setStatus(id: String, status: FindingStatus)

    /** Applies saved statuses by finding id. Unknown ids are ignored. */
    fun restore(statuses: Map<String, FindingStatus>)

    /** Drops every status change made this session. Called on sign-out. */
    fun reset()
}

/** Where the breach-lookup consent answer is kept between launches. */
interface BreachConsentStore {
    fun load(): Boolean
    fun save(granted: Boolean)
}

/** In-memory store for tests and previews. Starts refused unless told otherwise. */
class MemoryBreachConsentStore(initial: Boolean = false) : BreachConsentStore {
    private var value = initial
    override fun load(): Boolean = value
    override fun save(granted: Boolean) {
        value = granted
    }
}

/** Keeps the breach-lookup answer in app-private SharedPreferences. Any failure reads as "not granted". */
class SharedPrefsBreachConsentStore(context: Context) : BreachConsentStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): Boolean = try {
        prefs.getBoolean(KEY, false)
    } catch (_: RuntimeException) {
        false
    }

    override fun save(granted: Boolean) {
        try {
            prefs.edit().putBoolean(KEY, granted).apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the answer still holds for this process.
        }
    }

    private companion object {
        const val PREFS = "gnosis_consent"
        const val KEY = "breach_lookup"
    }
}

/** Demo findings only. No scanner or breach index is connected in this build. */
class FakeGnosisRepository : GnosisRepository {

    private val store = MutableStateFlow(demoFindings())

    override val findings: StateFlow<List<Finding>> = store

    override fun setStatus(id: String, status: FindingStatus) {
        store.update { list -> list.map { if (it.id == id) it.copy(status = status) else it } }
    }

    override fun restore(statuses: Map<String, FindingStatus>) {
        store.value = demoFindings().map { it.copy(status = statuses[it.id] ?: it.status) }
    }

    /** Back to the demo set, so the next person on this device never sees the last person's progress. */
    override fun reset() {
        store.value = demoFindings()
    }

    private fun demoFindings(): List<Finding> =
        listOf(
            Finding(
                id = "f1",
                title = "Password reused on two accounts",
                area = Area.Accounts,
                severity = Severity.High,
                status = FindingStatus.Open,
                advice = "Change the password on each account and store them in a password manager.",
            ),
            Finding(
                id = "f2",
                title = "Two-step sign-in is off on email",
                area = Area.Accounts,
                severity = Severity.Critical,
                status = FindingStatus.Open,
                advice = "Turn on two-step sign-in for the mailbox that resets your other accounts.",
            ),
            Finding(
                id = "f3",
                title = "Screen lock is not set",
                area = Area.Devices,
                severity = Severity.High,
                status = FindingStatus.InProgress,
                advice = "Set a screen lock with at least six digits or a biometric plus a PIN.",
            ),
            Finding(
                id = "f4",
                title = "Old OS security patch",
                area = Area.Devices,
                severity = Severity.Medium,
                status = FindingStatus.Open,
                advice = "Install the latest system update when your device offers it.",
            ),
            Finding(
                id = "f5",
                title = "Location shared with a public link",
                area = Area.Sharing,
                severity = Severity.Medium,
                status = FindingStatus.Open,
                advice = "Revoke the public link on the shared folder and share with named people only.",
            ),
            Finding(
                id = "f6",
                title = "Address appears in an old breach",
                area = Area.Breaches,
                severity = Severity.Low,
                status = FindingStatus.Accepted,
                advice = "Watch for phishing that uses this address. Accepted until a new breach shows up.",
            ),
            Finding(
                id = "f7",
                title = "Recovery codes saved in a note",
                area = Area.Accounts,
                severity = Severity.Medium,
                status = FindingStatus.Resolved,
                advice = "Store recovery codes offline, not in a plain-text note.",
            ),
        )
}
