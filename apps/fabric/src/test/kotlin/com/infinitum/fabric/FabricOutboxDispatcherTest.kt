package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FabricOutboxDispatcherTest {

    private fun queue(vararg texts: String): List<OutboxItem> {
        var q: List<OutboxItem> = emptyList()
        texts.forEachIndexed { i, t ->
            q = FabricOutbox.enqueue(q, "ops", t, nowMillis = (i + 1).toLong())!!
        }
        return q
    }

    @Test
    fun acceptedItemsAreSentOldestFirst() {
        val sentOrder = mutableListOf<String>()
        val out = FabricOutboxDispatcher.drain(queue("one", "two"), FabricTransport { item ->
            sentOrder += item.text
            true
        })
        assertEquals(listOf("one", "two"), sentOrder)
        assertEquals(listOf(OutboxState.Sent, OutboxState.Sent), out.map { it.state })
    }

    @Test
    fun refusedItemIsRetriedUntilMaxAttemptsThenStops() {
        var calls = 0
        val out = FabricOutboxDispatcher.drain(queue("hello"), FabricTransport {
            calls++
            false
        })
        assertEquals(FabricOutbox.MAX_ATTEMPTS, calls)
        assertEquals(OutboxState.Failed, out.single().state)
        assertEquals(FabricOutbox.MAX_ATTEMPTS, out.single().attempts)
        assertNull(FabricOutbox.nextToSend(out))
    }

    @Test
    fun throwingTransportCountsAsRefusal() {
        val out = FabricOutboxDispatcher.drain(queue("x"), FabricTransport { throw IllegalStateException("offline") })
        assertEquals(OutboxState.Failed, out.single().state)
        assertEquals(FabricOutbox.MAX_ATTEMPTS, out.single().attempts)
    }

    @Test
    fun laterItemIsSentWhenEarlierOneIsRefused() {
        val out = FabricOutboxDispatcher.drain(queue("bad", "good"), FabricTransport { it.text == "good" })
        val byText = out.associateBy { it.text }
        assertEquals(OutboxState.Sent, byText.getValue("good").state)
        assertEquals(OutboxState.Failed, byText.getValue("bad").state)
    }

    @Test
    fun emptyQueueIsUnchanged() {
        assertEquals(emptyList<OutboxItem>(), FabricOutboxDispatcher.drain(emptyList(), FabricTransport { true }))
    }

    @Test
    fun maxStepsBoundsTheLoop() {
        var calls = 0
        val out = FabricOutboxDispatcher.drain(queue("a", "b", "c"), FabricTransport {
            calls++
            true
        }, maxSteps = 2)
        assertEquals(2, calls)
        assertEquals(listOf(OutboxState.Sent, OutboxState.Sent, OutboxState.Queued), out.map { it.state })
    }
}
