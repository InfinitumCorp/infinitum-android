package com.infinitum.fabric

import android.content.Context
import com.infinitum.core.analytics.AmplitudeAnalytics
import com.infinitum.core.analytics.InfinitumAnalytics
import com.infinitum.core.auth.AndroidSessionStore
import com.infinitum.core.auth.CumulusIdAuth
import com.infinitum.core.auth.CumulusIdConfig
import com.infinitum.core.auth.HttpTokenExchanger
import com.infinitum.core.network.HttpUrlConnectionClient

/** Hand-wired dependency graph for Fabric. Demo conversations only; no transport yet. */
class FabricContainer(context: Context) {

    val analytics: InfinitumAnalytics = AmplitudeAnalytics.create(
        context = context,
        apiKey = BuildConfig.AMPLITUDE_API_KEY,
    )

    val auth: CumulusIdAuth = CumulusIdAuth(
        config = CumulusIdConfig(
            issuer = BuildConfig.CUMULUS_ISSUER,
            clientId = BuildConfig.CUMULUS_CLIENT_ID,
            redirectUri = REDIRECT_URI,
        ),
        exchanger = HttpTokenExchanger(HttpUrlConnectionClient()),
        store = AndroidSessionStore(context, prefsName = "fabric_session"),
    )

    val conversations: FabricRepository = FakeFabricRepository()

    companion object {
        const val REDIRECT_URI = "com.infinitum.fabric://callback"
    }
}

/** Messaging source. The demo implementation keeps everything in memory. */
interface FabricRepository {
    fun conversations(): List<Conversation>
    fun send(conversationId: String, draft: String, nowMillis: Long): Conversation?
}

class FakeFabricRepository : FabricRepository {

    private val store: MutableList<Conversation> = mutableListOf(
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
        return updated
    }
}
