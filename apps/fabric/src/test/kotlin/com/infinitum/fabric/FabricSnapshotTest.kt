package com.infinitum.fabric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FabricSnapshotTest {

    @Test
    fun sentMessagesSurviveARoundTrip() {
        val repo = FakeFabricRepository()
        repo.send("design", "Привет \"team\"\nsecond line", 1_800_000_000_000)

        val restored = FakeFabricRepository()
        restored.restore(FabricSnapshot.decode(FabricSnapshot.encode(repo.conversations())))

        assertEquals(repo.conversations(), restored.conversations())
    }

    @Test
    fun damagedDataThrows() {
        listOf("not json", "{}", """{"version":2,"conversations":[]}""").forEach { bad ->
            assertThrows(Exception::class.java) { FabricSnapshot.decode(bad) }
        }
    }

    @Test
    fun sendingAndResettingTickTheRevision() {
        val repo = FakeFabricRepository()
        val start = repo.revision.value
        repo.send("team", "hi", 1)
        val afterSend = repo.revision.value
        assertNotEquals(start, afterSend)
        repo.reset()
        assertNotEquals(afterSend, repo.revision.value)
    }

    @Test
    fun aRefusedSendIsNotAChange() {
        val repo = FakeFabricRepository()
        val start = repo.revision.value
        repo.send("team", "   ", 1)
        repo.send("nowhere", "hi", 1)
        assertEquals(start, repo.revision.value)
    }
}
