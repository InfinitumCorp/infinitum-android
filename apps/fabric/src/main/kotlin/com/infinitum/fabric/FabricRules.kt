package com.infinitum.fabric

/**
 * Pure Kotlin rules for the Fabric messaging and call UI. No transport, no crypto.
 * Fabric in this build is a demo: messages never leave the device and are not encrypted.
 */
object FabricRules {

    const val MAX_MESSAGE_LENGTH = 2000

    /** Trims the draft. Returns null when it should not be sent. */
    fun normalizeDraft(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_MESSAGE_LENGTH) return null
        return trimmed
    }

    fun draftError(raw: String): String? = when {
        raw.isBlank() -> "Write a message first."
        raw.trim().length > MAX_MESSAGE_LENGTH -> "Messages are limited to $MAX_MESSAGE_LENGTH characters."
        else -> null
    }
}

data class ChatMessage(
    val id: Long,
    val fromMe: Boolean,
    val text: String,
    val sentAtMillis: Long,
)

data class Conversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val unread: Int = 0,
) {
    val lastActivityMillis: Long get() = messages.maxOfOrNull { it.sentAtMillis } ?: 0L
    val preview: String get() = messages.lastOrNull()?.text.orEmpty()
}

/** Newest activity first. Conversations with no messages sort last. */
fun List<Conversation>.newestFirst(): List<Conversation> =
    sortedWith(compareByDescending<Conversation> { it.lastActivityMillis }.thenBy { it.title })

/** Appends an outgoing message and clears its unread count. Returns null if the draft is refused. */
fun Conversation.withOutgoing(draft: String, nowMillis: Long): Conversation? {
    val text = FabricRules.normalizeDraft(draft) ?: return null
    val nextId = (messages.maxOfOrNull { it.id } ?: 0L) + 1
    return copy(
        messages = messages + ChatMessage(nextId, fromMe = true, text = text, sentAtMillis = nowMillis),
        unread = 0,
    )
}

sealed interface CallState {
    data object Idle : CallState
    data class Ringing(val peer: String, val video: Boolean) : CallState
    data class Connected(val peer: String, val video: Boolean, val muted: Boolean, val cameraOn: Boolean) : CallState
    data class Ended(val peer: String) : CallState
}

/** Voice and video call UI state machine. Stubs only: no audio or video is captured. */
object CallRules {

    fun start(peer: String, video: Boolean): CallState = CallState.Ringing(peer, video)

    fun accept(state: CallState): CallState = when (state) {
        is CallState.Ringing -> CallState.Connected(state.peer, state.video, muted = false, cameraOn = state.video)
        else -> state
    }

    fun decline(state: CallState): CallState = when (state) {
        is CallState.Ringing -> CallState.Ended(state.peer)
        else -> state
    }

    fun hangUp(state: CallState): CallState = when (state) {
        is CallState.Connected -> CallState.Ended(state.peer)
        is CallState.Ringing -> CallState.Ended(state.peer)
        else -> state
    }

    /** Mute only applies while connected. */
    fun toggleMute(state: CallState): CallState =
        if (state is CallState.Connected) state.copy(muted = !state.muted) else state

    /** Camera only applies to a connected video call. */
    fun toggleCamera(state: CallState): CallState =
        if (state is CallState.Connected && state.video) state.copy(cameraOn = !state.cameraOn) else state
}
