package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FabricRulesTest {

    private fun convo(id: String, title: String, vararg times: Long) = Conversation(
        id = id,
        title = title,
        messages = times.mapIndexed { i, t -> ChatMessage(i + 1L, false, "m$i", t) },
    )

    @Test
    fun blankDraftIsRefused() {
        assertNull(FabricRules.normalizeDraft("   "))
        assertEquals("Write a message first.", FabricRules.draftError("   "))
    }

    @Test
    fun draftIsTrimmed() {
        assertEquals("hello", FabricRules.normalizeDraft("  hello \n"))
    }

    @Test
    fun overlongDraftIsRefused() {
        val long = "a".repeat(FabricRules.MAX_MESSAGE_LENGTH + 1)
        assertNull(FabricRules.normalizeDraft(long))
        assertTrue(FabricRules.draftError(long)!!.contains("${FabricRules.MAX_MESSAGE_LENGTH}"))
    }

    @Test
    fun maxLengthDraftIsAccepted() {
        val max = "a".repeat(FabricRules.MAX_MESSAGE_LENGTH)
        assertEquals(max, FabricRules.normalizeDraft(max))
        assertNull(FabricRules.draftError(max))
    }

    @Test
    fun conversationsSortNewestFirstWithEmptyLast() {
        val list = listOf(
            convo("a", "Alpha", 100L),
            convo("b", "Empty"),
            convo("c", "Gamma", 300L),
        ).newestFirst()
        assertEquals(listOf("c", "a", "b"), list.map { it.id })
    }

    @Test
    fun outgoingMessageAppendsAndClearsUnread() {
        val base = convo("a", "Alpha", 100L).copy(unread = 3)
        val updated = base.withOutgoing("  ok  ", nowMillis = 500L)!!
        assertEquals(0, updated.unread)
        assertEquals("ok", updated.preview)
        assertTrue(updated.messages.last().fromMe)
        assertEquals(500L, updated.lastActivityMillis)
        assertEquals(2L, updated.messages.last().id)
    }

    @Test
    fun blankOutgoingIsRefusedWithoutChangingConversation() {
        val base = convo("a", "Alpha", 100L)
        assertNull(base.withOutgoing("   ", nowMillis = 500L))
    }

    @Test
    fun fakeRepositorySendUpdatesConversation() {
        val repo = FakeFabricRepository()
        val updated = repo.send("ops", "hi there", nowMillis = 42L)
        assertEquals("hi there", updated?.preview)
        assertNull(repo.send("missing", "x", nowMillis = 1L))
        assertNull(repo.send("ops", "   ", nowMillis = 1L))
    }
}
