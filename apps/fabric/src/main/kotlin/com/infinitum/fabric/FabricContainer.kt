package com.infinitum.fabric

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient
import com.infinitum.core.persist.AccountSnapshots
import com.infinitum.core.persist.AndroidSnapshotStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Hand-wired dependency graph for Fabric. Demo conversations only; no transport yet. */
class FabricContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = FabricAuthWiring.create(
        issuer = BuildConfig.CUMULUS_ISSUER,
        clientId = BuildConfig.CUMULUS_CLIENT_ID,
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = FabricAuthWiring.SESSION_PREFS),
    )

    val conversations: FabricRepository = FakeFabricRepository()

    /** Keeps conversations across restarts, for the signed-in account only. */
    private val saved = AccountSnapshots(
        store = AndroidSnapshotStore(context),
        capture = { FabricSnapshot.encode(conversations.conversations()) },
        restore = { conversations.restore(FabricSnapshot.decode(it)) },
        reset = conversations::reset,
    ).apply { bind(auth.state, conversations.revision) }

    /**
     * Signs out and deletes every sent message, saved and in memory, so the next person to sign in
     * on this device cannot read them.
     */
    fun signOut() {
        saved.forget()
        auth.signOut()
    }

    companion object {
        @Volatile
        private var instance: FabricContainer? = null

        /**
         * One graph per process, built on the application context. Activity recreation (rotation,
         * dark-mode or locale change) reuses it, so in-memory data, the sign-in in flight and the
         * single Amplitude instance survive instead of being rebuilt per activity.
         */
        fun get(context: Context): FabricContainer =
            instance ?: synchronized(this) {
                instance ?: FabricContainer(context.applicationContext).also { instance = it }
            }

        const val REDIRECT_URI = "com.infinitum.fabric://callback"
    }
}

/** Messaging source. The demo implementation has no transport; everything stays on the device. */
interface FabricRepository {
    fun conversations(): List<Conversation>
    fun send(conversationId: String, draft: String, nowMillis: Long): Conversation?

    /** Back to the starting conversations. Called on sign-out. */
    fun reset()

    /** Replaces every conversation with a saved copy. */
    fun restore(saved: List<Conversation>)

    /** Ticks after every change, so the conversations can be saved. */
    val revision: StateFlow<Int>
}

class FakeFabricRepository : FabricRepository {

    private val store: MutableList<Conversation> = demoConversations()

    private val revisionState = MutableStateFlow(0)
    override val revision: StateFlow<Int> = revisionState.asStateFlow()

    override fun reset() = restore(demoConversations())

    override fun restore(saved: List<Conversation>) {
        store.clear()
        store.addAll(saved)
        revisionState.value++
    }

    private fun demoConversations(): MutableList<Conversation> = mutableListOf(
        Conversation(
            id = "team",
            title = "Product team",
            messages = listOf(
                ChatMessage(1, false, "Build 7 is in review.", 1_700_000_000_000),
                ChatMessage(2, true, "Thanks, I will check the Veil shell today.", 1_700_000_600_000),
            ),
            unread = 1,
        ),
        Conversation(
            id = "ops",
            title = "Operations",
            messages = listOf(
                ChatMessage(1, false, "Demo data only. Nothing here is sent anywhere.", 1_700_000_300_000),
            ),
        ),
        Conversation(
            id = "design",
            title = "Design review",
            messages = emptyList(),
        ),
    )

    override fun conversations(): List<Conversation> = store.toList().newestFirst()

    override fun send(conversationId: String, draft: String, nowMillis: Long): Conversation? {
        val index = store.indexOfFirst { it.id == conversationId }
        if (index < 0) return null
        val updated = store[index].withOutgoing(draft, nowMillis) ?: return null
        store[index] = updated
        revisionState.value++
        return updated
    }
}
