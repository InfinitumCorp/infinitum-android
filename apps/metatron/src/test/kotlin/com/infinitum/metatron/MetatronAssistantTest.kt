package com.infinitum.metatron

import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.AiReply
import com.infinitum.core.ai.ChatMessage
import com.infinitum.core.ai.FakeAiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetatronAssistantTest {

    private val history = listOf(ChatMessage(ChatMessage.Role.USER, "hi"))

    @Test
    fun workingAssistantReplyIsReturned() = runBlocking {
        assertEquals("fake", MetatronRules.safeReply(FakeAiClient(), history)?.model)
    }

    @Test
    fun failingAssistantReturnsNullInsteadOfCrashing() = runBlocking {
        val broken = object : AiClient {
            override suspend fun reply(history: List<ChatMessage>): AiReply = throw java.io.IOException("offline")
        }
        assertNull(MetatronRules.safeReply(broken, history))
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsPassedOn() {
        val cancelled = object : AiClient {
            override suspend fun reply(history: List<ChatMessage>): AiReply = throw CancellationException("closed")
        }
        runBlocking { MetatronRules.safeReply(cancelled, history) }
    }
}
