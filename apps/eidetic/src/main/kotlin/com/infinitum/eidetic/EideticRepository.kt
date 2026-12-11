package com.infinitum.eidetic

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Source of identity facts. The demo implementation keeps everything in memory on the device. */
interface EideticRepository {
    val facts: StateFlow<List<IdentityFact>>
}

/** Demo facts only. Nothing is read from the device, the network or the person's real records. */
class FakeEideticRepository : EideticRepository {
    private val store = MutableStateFlow(
        listOf(
            IdentityFact(id = "email", label = "Sign-in email", value = "demo@example.com", verified = true),
            IdentityFact(id = "phone", label = "Phone", value = "+15550100123", verified = false),
            IdentityFact(id = "passport", label = "Passport number", value = "X1234567", verified = false),
        ),
    )

    override val facts: StateFlow<List<IdentityFact>> = store
}

/** Where consent answers are kept between launches. */
interface ConsentStore {
    fun load(): Map<ConsentScope, Boolean>
    fun save(answers: Map<ConsentScope, Boolean>)

    /** Forgets every stored answer (all scopes back to undecided). Used on sign-out. */
    fun clear() = save(emptyMap())
}

/** Keeps consent answers in app-private SharedPreferences. Failures fall back to "not decided". */
class SharedPrefsConsentStore(context: Context) : ConsentStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): Map<ConsentScope, Boolean> = try {
        ConsentScope.entries
            .filter { prefs.contains(it.name) }
            .associateWith { prefs.getBoolean(it.name, false) }
    } catch (_: RuntimeException) {
        emptyMap()
    }

    override fun save(answers: Map<ConsentScope, Boolean>) {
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
        const val PREFS = "eidetic_consent"
    }
}

/** In-memory consent store for previews and tests. */
class MemoryConsentStore(private var initial: Map<ConsentScope, Boolean> = emptyMap()) : ConsentStore {
    override fun load(): Map<ConsentScope, Boolean> = initial
    override fun save(answers: Map<ConsentScope, Boolean>) {
        initial = answers
    }
}

/** Holds the consent answers as state and writes every change to the store. */
class ConsentController(private val store: ConsentStore) {
    private val state = MutableStateFlow(store.load())
    val answers: StateFlow<Answers> = state

    fun setAnswer(scope: ConsentScope, allowed: Boolean) {
        state.update { EideticRules.withAnswer(it, scope, allowed) }
        store.save(state.value)
    }

    fun saveAll(draft: Map<ConsentScope, Boolean>) {
        state.value = EideticRules.fromDraft(draft)
        store.save(state.value)
    }

    fun revokeAll() {
        state.value = EideticRules.revokeAll()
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
