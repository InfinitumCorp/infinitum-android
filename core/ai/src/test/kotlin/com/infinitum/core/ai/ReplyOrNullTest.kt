package com.infinitum.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyOrNullTest {

    private val history = listOf(ChatMessage(ChatMessage.Role.USER, "status"))

    @Test
    fun replyIsPassedThrough() = runTest {
        val reply = FakeAiClient().replyOrNull(history)
        assertEquals("fake", reply?.model)
        assertTrue(reply!!.text.contains("status"))
    }

    @Test
    fun failureBecomesNull() = runTest {
        val broken = object : AiClient {
            override suspend fun reply(history: List<ChatMessage>): AiReply = error("provider down")
        }
        assertNull(broken.replyOrNull(history))
    }

    @Test
    fun cancellationIsRethrown() = runTest {
        val cancelled = object : AiClient {
            override suspend fun reply(history: List<ChatMessage>): AiReply = throw CancellationException("closed")
        }
        try {
            cancelled.replyOrNull(history)
            throw AssertionError("expected CancellationException")
        } catch (_: CancellationException) {
            // ok
        }
    }
}
