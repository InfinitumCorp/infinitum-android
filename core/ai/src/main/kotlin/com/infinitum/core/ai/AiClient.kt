package com.infinitum.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** One message in a conversation with an assistant. */
data class ChatMessage(val role: Role, val text: String) {
    enum class Role { USER, ASSISTANT }
}

/** Assistant reply. [model] names the backend that produced it, or "fake" for stubs. */
data class AiReply(val text: String, val model: String)

/**
 * Model-agnostic assistant client. Commercial apps code against this interface; the concrete
 * provider (Qwen via OmniRoute on Infinitum infrastructure, for example) is wired per app.
 */
interface AiClient {
    suspend fun reply(history: List<ChatMessage>): AiReply
}

/**
 * [AiClient.reply] that never crashes the caller: any failure (network, parsing, provider error)
 * returns null so a screen can recover. Cancellation (the screen closed) is passed on as usual.
 */
suspend fun AiClient.replyOrNull(history: List<ChatMessage>): AiReply? = try {
    reply(history)
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/**
 * Takes back [message] after its reply failed, so it can be sent again. Messages compare by role
 * and text, so the same question asked twice is two equal entries: the failed one is always the
 * latest, and [MutableList.remove] would delete the earlier, answered copy instead (leaving its
 * reply under the failed one). Returns false when [message] is not in the list.
 */
fun MutableList<ChatMessage>.removeLatest(message: ChatMessage): Boolean {
    val index = lastIndexOf(message)
    if (index < 0) return false
    removeAt(index)
    return true
}

/** Deterministic stub for UI work and tests. Echoes the last user message with a canned lead-in. */
class FakeAiClient(private val latencyMillis: Long = 0L) : AiClient {
    override suspend fun reply(history: List<ChatMessage>): AiReply {
        if (latencyMillis > 0) delay(latencyMillis)
        val last = history.lastOrNull { it.role == ChatMessage.Role.USER }?.text.orEmpty()
        val text = if (last.isBlank()) {
            "Ask me anything about your workspace."
        } else {
            "Noted: \"$last\". This is a stub reply. A live model is not connected in this build."
        }
        return AiReply(text = text, model = "fake")
    }
}
