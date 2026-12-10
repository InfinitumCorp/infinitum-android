package com.infinitum.architect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BoardSnapshotTest {

    @Test
    fun boardSurvivesARoundTrip() {
        val board = ExecutionBoard()
        val added = board.addItem("p-ops", "Ship \"v2\"")!!
        board.block(added.id, "w5")
        board.advance("w3")

        val restored = ExecutionBoard()
        BoardSnapshot.restore(BoardSnapshot.encode(board), restored)

        assertEquals(board.projects.value, restored.projects.value)
        assertEquals(board.items.value, restored.items.value)
        assertEquals(board.activity.value, restored.activity.value)
    }

    @Test
    fun itemsAddedAfterARestoreGetNewIds() {
        val board = ExecutionBoard()
        val first = board.addItem("p-ops", "One")!!
        val restored = ExecutionBoard()
        BoardSnapshot.restore(BoardSnapshot.encode(board), restored)

        val second = restored.addItem("p-ops", "Two")!!

        assertEquals(restored.items.value.size, restored.items.value.map { it.id }.toSet().size)
        assert(first.id != second.id)
    }

    @Test
    fun damagedDataThrowsAndChangesNothing() {
        val board = ExecutionBoard()
        val good = BoardSnapshot.encode(board)
        board.addItem("p-ops", "Keep me")
        val before = board.items.value

        listOf("not json", "{}", good.replace("BACKLOG", "SOMEDAY")).forEach { bad ->
            assertThrows(Exception::class.java) { BoardSnapshot.restore(bad, board) }
        }
        assertEquals(before, board.items.value)
    }
}
