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
    @Test
    fun snapshotsThatWouldRepeatAListKeyAreRefused() {
        fun conv(id: String, vararg messageIds: Long, unread: Int = 0) =
            """{"id":"$id","title":"t","unread":$unread,"messages":[${
                messageIds.joinToString(",") { """{"id":$it,"fromMe":true,"text":"x","sentAt":1}""" }
            }]}"""
        fun snap(vararg conversations: String) = """{"version":1,"conversations":[${conversations.joinToString(",")}]}"""

        assertEquals(2, FabricSnapshot.decode(snap(conv("a", 1, 2), conv("b", 1))).size)
        listOf(
            snap(conv("a", 1), conv("a", 2)),
            snap(conv("a", 1, 1)),
            snap(conv("a", 0)),
            snap(conv("a", Long.MAX_VALUE)),
            snap(conv("a", 1, unread = -1)),
        ).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { FabricSnapshot.decode(bad) }
        }
    }
}
