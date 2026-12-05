package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FabricOutboxTest {

    private fun queueWithOne(): List<OutboxItem> =
        FabricOutbox.enqueue(emptyList(), "ops", "hello", nowMillis = 100L)!!

    @Test
    fun blankDraftIsNotQueued() {
        assertNull(FabricOutbox.enqueue(emptyList(), "ops", "   ", nowMillis = 1L))
    }

    @Test
    fun enqueueTrimsAndAssignsIncreasingIds() {
        val first = FabricOutbox.enqueue(emptyList(), "ops", "  one ", nowMillis = 1L)!!
        val second = FabricOutbox.enqueue(first, "ops", "two", nowMillis = 2L)!!
        assertEquals(listOf(1L, 2L), second.map { it.localId })
        assertEquals("one", second[0].text)
        assertEquals(OutboxState.Queued, second[0].state)
    }

    @Test
    fun happyPathQueuedToSending() {
        val q = FabricOutbox.markSending(queueWithOne(), 1L)
        assertEquals(OutboxState.Sending, q.single().state)
        assertEquals(1, q.single().attempts)
        val done = FabricOutbox.markSent(q, 1L)
        assertEquals(OutboxState.Sent, done.single().state)
    }

    @Test
    fun sentItemIsNotSendableAgain() {
        val sent = FabricOutbox.markSent(FabricOutbox.markSending(queueWithOne(), 1L), 1L)
        assertFalse(FabricOutbox.isSendable(sent.single()))
        assertNull(FabricOutbox.nextToSend(sent))
    }

    @Test
    fun markSentOnlyAppliesToSending() {
        val q = queueWithOne()
        assertEquals(OutboxState.Queued, FabricOutbox.markSent(q, 1L).single().state)
    }

    @Test
    fun markFailedOnlyAppliesToSending() {
        val q = queueWithOne()
        assertEquals(OutboxState.Queued, FabricOutbox.markFailed(q, 1L).single().state)
    }

    @Test
    fun failedItemIsRetriedUntilMaxAttempts() {
        var q = queueWithOne()
        repeat(FabricOutbox.MAX_ATTEMPTS) {
            assertTrue(FabricOutbox.nextToSend(q) != null)
            q = FabricOutbox.markFailed(FabricOutbox.markSending(q, 1L), 1L)
        }
        assertEquals(FabricOutbox.MAX_ATTEMPTS, q.single().attempts)
        assertEquals(OutboxState.Failed, q.single().state)
        assertNull(FabricOutbox.nextToSend(q))
        // A spent item cannot be pushed back to Sending.
        assertEquals(OutboxState.Failed, FabricOutbox.markSending(q, 1L).single().state)
    }

    @Test
    fun nextToSendPicksOldestSendableItem() {
        val q = FabricOutbox.enqueue(
            FabricOutbox.enqueue(emptyList(), "a", "late", nowMillis = 500L)!!,
            "b",
            "early",
            nowMillis = 50L,
        )!!
        assertEquals("early", FabricOutbox.nextToSend(q)!!.text)
    }

    @Test
    fun unknownIdChangesNothing() {
        val q = queueWithOne()
        assertEquals(q, FabricOutbox.markSending(q, 99L))
        assertEquals(q, FabricOutbox.markSent(q, 99L))
        assertEquals(q, FabricOutbox.markFailed(q, 99L))
    }
}
