package com.infinitum.fabric

/**
 * Pure outbox state machine for outgoing Fabric messages. It is the seam a real transport
 * will use later: enqueue, then take the next item, mark it sending, then sent or failed.
 * Nothing in this build calls a network. The demo repository does not use it yet; FabricOutboxDispatcher is the
 * tested drain loop that a real FabricTransport will plug into.
 */
enum class OutboxState { Queued, Sending, Sent, Failed }

data class OutboxItem(
    val localId: Long,
    val conversationId: String,
    val text: String,
    val queuedAtMillis: Long,
    val state: OutboxState = OutboxState.Queued,
    val attempts: Int = 0,
)

object FabricOutbox {

    /** A failed message is retried until it has been attempted this many times. */
    const val MAX_ATTEMPTS = 3

    /** Adds a message to the end of the queue. Returns null when the draft is refused. */
    fun enqueue(
        queue: List<OutboxItem>,
        conversationId: String,
        draft: String,
        nowMillis: Long,
    ): List<OutboxItem>? {
        val text = FabricRules.normalizeDraft(draft) ?: return null
        val nextId = (queue.maxOfOrNull { it.localId } ?: 0L) + 1
        return queue + OutboxItem(
            localId = nextId,
            conversationId = conversationId,
            text = text,
            queuedAtMillis = nowMillis,
        )
    }

    /** True when this item may be handed to the transport now. */
    fun isSendable(item: OutboxItem): Boolean = when (item.state) {
        OutboxState.Queued -> true
        OutboxState.Failed -> item.attempts < MAX_ATTEMPTS
        OutboxState.Sending, OutboxState.Sent -> false
    }

    /** The oldest item that can be sent now, or null when nothing is due. */
    fun nextToSend(queue: List<OutboxItem>): OutboxItem? =
        queue.filter(::isSendable).minByOrNull { it.queuedAtMillis }

    /** Moves a sendable item to Sending and counts the attempt. Other states are left alone. */
    fun markSending(queue: List<OutboxItem>, localId: Long): List<OutboxItem> =
        update(queue, localId) { item ->
            if (isSendable(item)) item.copy(state = OutboxState.Sending, attempts = item.attempts + 1) else item
        }

    /** Only an item that is Sending can become Sent. */
    fun markSent(queue: List<OutboxItem>, localId: Long): List<OutboxItem> =
        update(queue, localId) { item ->
            if (item.state == OutboxState.Sending) item.copy(state = OutboxState.Sent) else item
        }

    /** Only an item that is Sending can fail. A failed item stays retryable until MAX_ATTEMPTS. */
    fun markFailed(queue: List<OutboxItem>, localId: Long): List<OutboxItem> =
        update(queue, localId) { item ->
            if (item.state == OutboxState.Sending) item.copy(state = OutboxState.Failed) else item
        }

    private fun update(
        queue: List<OutboxItem>,
        localId: Long,
        change: (OutboxItem) -> OutboxItem,
    ): List<OutboxItem> = queue.map { if (it.localId == localId) change(it) else it }
}

/** The network seam. A real transport implements this; tests use a fake. Returns true when the server accepted the message. */
fun interface FabricTransport {
    fun send(item: OutboxItem): Boolean
}

object FabricOutboxDispatcher {

    /**
     * Sends queued items one at a time, oldest first, until nothing is sendable or [maxSteps] is reached.
     * An accepted item becomes Sent; a refused item becomes Failed and is retried later until MAX_ATTEMPTS.
     * A transport that throws counts as a refusal. Returns the updated queue.
     */
    fun drain(
        queue: List<OutboxItem>,
        transport: FabricTransport,
        maxSteps: Int = 1_000,
    ): List<OutboxItem> {
        var current = queue
        repeat(maxSteps) {
            val next = FabricOutbox.nextToSend(current) ?: return current
            current = FabricOutbox.markSending(current, next.localId)
            val sending = current.first { it.localId == next.localId }
            val accepted = try {
                transport.send(sending)
            } catch (_: Exception) {
                false
            }
            current = if (accepted) {
                FabricOutbox.markSent(current, next.localId)
            } else {
                FabricOutbox.markFailed(current, next.localId)
            }
        }
        return current
    }
}
