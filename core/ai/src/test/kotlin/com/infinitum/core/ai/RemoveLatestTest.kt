package com.infinitum.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoveLatestTest {

    private val question = ChatMessage(ChatMessage.Role.USER, "hi")
    private val answer = ChatMessage(ChatMessage.Role.ASSISTANT, "hello")

    @Test
    fun failedRepeatOfTheSameQuestionRemovesOnlyTheLatestCopy() {
        val transcript = mutableListOf(question, answer, question)
        assertTrue(transcript.removeLatest(question))
        assertEquals(listOf(question, answer), transcript)
    }

    @Test
    fun singleMessageIsRemoved() {
        val transcript = mutableListOf(question)
        assertTrue(transcript.removeLatest(question))
        assertTrue(transcript.isEmpty())
    }

    @Test
    fun absentMessageChangesNothing() {
        val transcript = mutableListOf(question, answer)
        assertFalse(transcript.removeLatest(ChatMessage(ChatMessage.Role.USER, "other")))
        assertEquals(listOf(question, answer), transcript)
    }

    @Test
    fun sameTextWithAnotherRoleIsNotRemoved() {
        val echo = ChatMessage(ChatMessage.Role.ASSISTANT, "hi")
        val transcript = mutableListOf(question, echo)
        assertTrue(transcript.removeLatest(question))
        assertEquals(listOf(echo), transcript)
    }
}
