package com.infinitum.hrvst

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Source of captures to review. The demo implementation keeps everything in memory on the device. */
interface CaptureRepository {
    val captures: StateFlow<List<Capture>>
    fun setStatus(id: String, status: ReviewStatus)
    fun addStubCapture(kind: CaptureKind, place: String?)

    /** Drops every capture and review decision made this session. Called on sign-out. */
    fun reset()
}

/** Demo captures only. Nothing comes from paired glasses, the microphone or the place service. */
class FakeCaptureRepository : CaptureRepository {
    private val store = MutableStateFlow(demoCaptures())

    override val captures: StateFlow<List<Capture>> = store

    override fun setStatus(id: String, status: ReviewStatus) {
        store.update { HrvstRules.withStatus(it, id, status) }
    }

    override fun addStubCapture(kind: CaptureKind, place: String?) {
        store.update { current ->
            val n = current.size + 1
            current + Capture(
                id = "stub-$n",
                kind = kind,
                title = "Stub ${kind.label.lowercase()} $n",
                capturedAt = "Stub · now",
                durationSeconds = if (kind == CaptureKind.Clip) 10 else null,
                place = place,
                status = ReviewStatus.New,
            )
        }
    }

    /** Back to the demo set, so the next person on this device never sees the last person's captures. */
    override fun reset() {
        store.value = demoCaptures()
    }

    private fun demoCaptures(): List<Capture> =
        listOf(
            Capture(
                id = "demo-1",
                kind = CaptureKind.Clip,
                title = "Demo clip: hallway walk",
                capturedAt = "Demo · 09:14",
                durationSeconds = 42,
                place = "Demo place A",
                status = ReviewStatus.New,
            ),
            Capture(
                id = "demo-2",
                kind = CaptureKind.Photo,
                title = "Demo photo: whiteboard",
                capturedAt = "Demo · 10:02",
                durationSeconds = null,
                place = null,
                status = ReviewStatus.Keep,
            ),
            Capture(
                id = "demo-3",
                kind = CaptureKind.Clip,
                title = "Demo clip: test run",
                capturedAt = "Demo · 11:40",
                durationSeconds = 125,
                place = null,
                status = ReviewStatus.Discard,
            ),
        )
}

/** Where consent answers are kept between launches. */
interface HrvstConsentStore {
    fun load(): HrvstAnswers
    fun save(answers: HrvstAnswers)

    /** Forgets every stored answer (all scopes back to undecided). Used on sign-out. */
    fun clear() = save(emptyMap())
}

/** Keeps consent answers in app-private SharedPreferences. Failures fall back to "not decided". */
class SharedPrefsHrvstConsentStore(context: Context) : HrvstConsentStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): HrvstAnswers = try {
        CaptureScope.entries
            .filter { prefs.contains(it.name) }
            .associateWith { prefs.getBoolean(it.name, false) }
    } catch (_: RuntimeException) {
        emptyMap()
    }

    override fun save(answers: HrvstAnswers) {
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
        const val PREFS = "hrvst_consent"
    }
}

/** Holds consent answers as state and writes every change to the store. */
class HrvstConsentController(private val store: HrvstConsentStore) {
    private val state = MutableStateFlow(store.load())
    val answers: StateFlow<HrvstAnswers> = state

    fun setAnswer(scope: CaptureScope, allowed: Boolean) {
        state.update { HrvstRules.withAnswer(it, scope, allowed) }
        store.save(state.value)
    }

    fun saveAll(draft: Map<CaptureScope, Boolean>) {
        state.value = HrvstRules.fromDraft(draft)
        store.save(state.value)
    }

    fun revokeAll() {
        state.value = HrvstRules.revokeAll()
        store.save(state.value)
    }

    /**
     * Back to undecided for every scope, in memory and in storage. Called on sign-out so the
     * next person to sign in on this device does not inherit these answers.
     */
    fun reset() {
        state.value = emptyMap()
        store.clear()
    }
}
