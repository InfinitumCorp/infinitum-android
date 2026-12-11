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

    @Test
    fun repeatedIdsAreRefused() {
        fun item(id: String) = """{"id":"$id","projectId":"p","title":"t","stage":"BACKLOG","blockedBy":[]}"""
        val project = """{"id":"p","name":"n","summary":"s"}"""
        fun snap(projects: List<String>, items: List<String>) =
            """{"version":1,"projects":[${projects.joinToString(",")}],"items":[${items.joinToString(",")}],"activity":[]}"""

        val board = ExecutionBoard()
        BoardSnapshot.restore(snap(listOf(project), listOf(item("a"), item("b"))), board)
        assertEquals(2, board.items.value.size)

        listOf(snap(listOf(project, project), listOf(item("a"))), snap(listOf(project), listOf(item("a"), item("a"))))
            .forEach { bad -> assertThrows(IllegalArgumentException::class.java) { BoardSnapshot.restore(bad, board) } }
        assertEquals(listOf("a", "b"), board.items.value.map { it.id })
    }

    @Test
    fun aBoardThatBreaksTheWaitingRulesIsRefused() {
        fun item(id: String, stage: String = "BACKLOG", project: String = "p", blockedBy: List<String> = emptyList()) =
            """{"id":"$id","projectId":"$project","title":"t","stage":"$stage","blockedBy":[${blockedBy.joinToString(",") { "\"$it\"" }}]}"""
        fun snap(vararg items: String) =
            """{"version":1,"projects":[{"id":"p","name":"n","summary":"s"}],"items":[${items.joinToString(",")}],"activity":[]}"""

        val board = ExecutionBoard()
        // A valid chain: c waits on b, b waits on a; a and b are done, c is open.
        BoardSnapshot.restore(snap(item("a", "DONE"), item("b", "DONE", blockedBy = listOf("a")), item("c", blockedBy = listOf("b", "a"))), board)
        assertEquals(listOf("a", "b", "c"), board.items.value.map { it.id })

        listOf(
            snap(item("a", project = "ghost")),
            snap(item("a", blockedBy = listOf("a"))),
            snap(item("a", blockedBy = listOf("ghost"))),
            snap(item("a", "DONE", blockedBy = listOf("b")), item("b")),
            snap(item("a", blockedBy = listOf("b")), item("b", blockedBy = listOf("a"))),
            snap(item("a", blockedBy = listOf("b")), item("b", blockedBy = listOf("c")), item("c", blockedBy = listOf("a"))),
        ).forEach { bad -> assertThrows(bad, IllegalArgumentException::class.java) { BoardSnapshot.restore(bad, board) } }
        assertEquals(listOf("a", "b", "c"), board.items.value.map { it.id })
    }

    @Test
    fun theDemoBoardPassesItsOwnRules() {
        val board = ExecutionBoard()
        BoardSnapshot.restore(BoardSnapshot.encode(board), ExecutionBoard())
    }
}
