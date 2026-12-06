package com.infinitum.core.ai

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiClientTest {
    private val client = FakeAiClient()

    @Test
    fun emptyHistoryGivesPrompt() = runTest {
        val reply = client.reply(emptyList())
        assertEquals("fake", reply.model)
        assertEquals("Ask me anything about your workspace.", reply.text)
    }

    @Test
    fun blankUserMessageGivesPrompt() = runTest {
        val reply = client.reply(listOf(ChatMessage(ChatMessage.Role.USER, "   ")))
        assertEquals("Ask me anything about your workspace.", reply.text)
    }

    @Test
    fun echoesLastUserMessageIgnoringAssistantTurns() = runTest {
        val reply = client.reply(
            listOf(
                ChatMessage(ChatMessage.Role.USER, "first"),
                ChatMessage(ChatMessage.Role.ASSISTANT, "ok"),
                ChatMessage(ChatMessage.Role.USER, "second"),
                ChatMessage(ChatMessage.Role.ASSISTANT, "sure"),
            ),
        )
        assertTrue(reply.text.contains("\"second\""))
        assertTrue(!reply.text.contains("first"))
    }
}
