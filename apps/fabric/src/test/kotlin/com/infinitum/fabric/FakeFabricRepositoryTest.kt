package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FakeFabricRepositoryTest {

    @Test
    fun resetDropsMessagesSentThisSession() {
        val repo = FakeFabricRepository()
        val start = repo.conversations()
        repo.send("ops", "private note", nowMillis = 1_800_000_000_000)

        repo.reset()

        assertEquals(start, repo.conversations())
        assertFalse(repo.conversations().flatMap { it.messages }.any { it.text == "private note" })
    }

    @Test
    fun conversationJustSentToMovesToTheTop() {
        val repo = FakeFabricRepository()
        assertEquals("design", repo.conversations().last().id)

        repo.send("design", "first message", nowMillis = 1_800_000_000_000)

        assertEquals("design", repo.conversations().first().id)
    }

    @Test
    fun sendStillWorksAfterReset() {
        val repo = FakeFabricRepository()
        repo.reset()
        assertEquals("again", repo.send("team", "again", nowMillis = 1_800_000_000_000)?.preview)
    }
}
