package com.infinitum.architect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionBoardTest {

    private val projects = listOf(Project("p", "Project", "summary"))
    private val items = listOf(
        WorkItem("a", "p", "Alpha", Stage.BACKLOG),
        WorkItem("b", "p", "Beta", Stage.IN_PROGRESS, blockedBy = setOf("a")),
        WorkItem("c", "p", "Gamma", Stage.DONE),
    )

    private fun board(now: Long = 1_000L) = ExecutionBoard(projects, items) { now }

    private fun ExecutionBoard.stageOf(id: String) = items.value.first { it.id == id }.stage

    @Test
    fun stageNextFollowsFlowAndStopsAtDone() {
        assertEquals(Stage.IN_PROGRESS, Stage.BACKLOG.next())
        assertEquals(Stage.REVIEW, Stage.IN_PROGRESS.next())
        assertEquals(Stage.DONE, Stage.REVIEW.next())
        assertNull(Stage.DONE.next())
    }

    @Test
    fun moveForwardAndReopen() {
        val b = board()
        assertEquals(BoardResult.Ok, b.move("a", Stage.IN_PROGRESS))
        assertEquals(Stage.IN_PROGRESS, b.stageOf("a"))
        assertEquals(BoardResult.Ok, b.move("c", Stage.REVIEW))
        assertEquals(Stage.REVIEW, b.stageOf("c"))
    }

    @Test
    fun moveToSameStageIsNoChange() {
        assertEquals(BoardResult.NoChange, board().move("a", Stage.BACKLOG))
    }

    @Test
    fun cannotFinishItemWhileBlockerOpen() {
        val b = board()
        val result = b.move("b", Stage.DONE)
        assertTrue(result is BoardResult.Rejected)
        assertEquals(Stage.IN_PROGRESS, b.stageOf("b"))
    }

    @Test
    fun finishingBlockerUnlocksDependent() {
        val b = board()
        assertEquals(BoardResult.Ok, b.move("a", Stage.DONE))
        assertEquals(BoardResult.Ok, b.move("b", Stage.DONE))
        assertEquals(Stage.DONE, b.stageOf("b"))
    }

    @Test
    fun advanceStopsAtDone() {
        val b = board()
        assertEquals(BoardResult.NoChange, b.advance("c"))
        assertEquals(BoardResult.Ok, b.advance("a"))
        assertEquals(Stage.IN_PROGRESS, b.stageOf("a"))
    }

    @Test
    fun unknownItemIsRejected() {
        assertTrue(board().move("missing", Stage.DONE) is BoardResult.Rejected)
    }

    @Test
    fun addItemTrimsTitleAndRejectsBlank() {
        val b = board()
        assertNull(b.addItem("p", "   "))
        assertNull(b.addItem("unknown-project", "Task"))
        val added = b.addItem("p", "  New task  ")
        assertEquals("New task", added?.title)
        assertEquals(Stage.BACKLOG, added?.stage)
        assertEquals(4, b.items.value.size)
    }

    @Test
    fun blockRejectsSelfAndUnknownAndIsIdempotent() {
        val b = board()
        assertTrue(b.block("a", "a") is BoardResult.Rejected)
        assertTrue(b.block("a", "zzz") is BoardResult.Rejected)
        assertEquals(BoardResult.Ok, b.block("a", "c"))
        assertEquals(BoardResult.NoChange, b.block("a", "c"))
    }

    /** A board whose items (x, y, z) start with no blockers, for clear-cut cycle tests. */
    private fun freshBoard(): ExecutionBoard = ExecutionBoard(
        projects = listOf(Project("p", "Project", "summary")),
        items = listOf(
            WorkItem("x", "p", "X", Stage.BACKLOG),
            WorkItem("y", "p", "Y", Stage.BACKLOG),
            WorkItem("z", "p", "Z", Stage.BACKLOG),
        ),
    ) { 1_000L }

    @Test
    fun blockRejectsDirectWaitingCycle() {
        val b = freshBoard()
        assertEquals(BoardResult.Ok, b.block("y", "x")) // y waits on x
        // Making x wait on y would close the loop x -> y -> x; refuse it.
        assertTrue(b.block("x", "y") is BoardResult.Rejected)
        assertEquals(setOf("x"), b.items.value.first { it.id == "y" }.blockedBy)
    }

    @Test
    fun blockRejectsTransitiveWaitingCycle() {
        val b = freshBoard()
        // Build the chain y waits on x, and x waits on z: y -> x -> z.
        assertEquals(BoardResult.Ok, b.block("x", "z"))
        assertEquals(BoardResult.Ok, b.block("y", "x"))
        // Making z wait on y would close the loop z -> y -> x -> z; refuse it.
        assertTrue(b.block("z", "y") is BoardResult.Rejected)
    }

    @Test
    fun unrelatedBlocksStillAllowedAfterCycleRefusal() {
        val b = freshBoard()
        assertEquals(BoardResult.Ok, b.block("y", "x")) // y waits on x
        assertTrue(b.block("x", "y") is BoardResult.Rejected) // cycle refused
        assertEquals(BoardResult.Ok, b.block("z", "x")) // unrelated edge still allowed
        assertEquals(setOf("x"), b.items.value.first { it.id == "z" }.blockedBy)
    }

    @Test
    fun unblockRemovesWait() {
        val b = board()
        assertEquals(BoardResult.Ok, b.unblock("b", "a"))
        assertEquals(BoardResult.Ok, b.move("b", Stage.DONE))
        assertEquals(BoardResult.NoChange, b.unblock("b", "a"))
    }

    @Test
    fun progressCountsDoneItemsPerProject() {
        val b = board()
        val progress = b.progressOf("p")
        assertEquals(3, progress.total)
        assertEquals(1, progress.done)
        assertEquals(1f / 3f, progress.fraction, 0.0001f)
        assertEquals(0f, Progress(total = 0, done = 0).fraction, 0f)
    }

    @Test
    fun activityIsNewestFirstAndRecordsOnlySuccessfulChanges() {
        var now = 1L
        val b = ExecutionBoard(projects, items) { now }
        b.move("a", Stage.IN_PROGRESS)
        now = 2L
        b.move("b", Stage.DONE) // rejected, must not log
        now = 3L
        b.addItem("p", "Delta")
        val log = b.activity.value
        assertEquals(2, log.size)
        assertEquals(3L, log.first().timestampMillis)
        assertTrue(log.last().message.startsWith("Moved"))
    }

    @Test
    fun itemsInFiltersByStage() {
        val b = board()
        assertEquals(listOf("a"), b.itemsIn(Stage.BACKLOG).map { it.id })
        assertTrue(b.itemsIn(Stage.REVIEW).isEmpty())
    }

    @Test
    fun demoPlanStartsWithRealisticShape() {
        val demo = ExecutionBoard()
        assertEquals(2, demo.projects.value.size)
        assertTrue(demo.items.value.isNotEmpty())
        assertTrue(demo.openBlockers(demo.items.value.first { it.id == "w2" }).isNotEmpty())
    }

    @Test
    fun removeItemDeletesAndLogsWhenNothingWaitsOnIt() {
        val b = board()
        assertEquals(BoardResult.Ok, b.removeItem("c"))
        assertNull(b.items.value.firstOrNull { it.id == "c" })
        assertEquals(2, b.items.value.size)
        assertTrue(b.activity.value.first().message.startsWith("Removed"))
    }

    @Test
    fun removeItemRejectsWhenAnotherItemWaitsOnIt() {
        val b = board()
        // "b" waits on "a", so "a" must stay.
        val result = b.removeItem("a")
        assertTrue(result is BoardResult.Rejected)
        assertTrue((result as BoardResult.Rejected).reason.contains("Beta"))
        assertEquals(3, b.items.value.size)
    }

    @Test
    fun removeItemRejectsUnknownId() {
        assertTrue(board().removeItem("missing") is BoardResult.Rejected)
    }

    @Test
    fun removingDependantFirstThenBlockerSucceeds() {
        val b = board()
        assertEquals(BoardResult.Ok, b.unblock("b", "a"))
        assertEquals(BoardResult.Ok, b.removeItem("a"))
        assertEquals(2, b.items.value.size)
    }

    @Test
    fun doneItemCannotBeMadeToWaitOnAnOpenItem() {
        val b = board()
        assertTrue(b.block("c", "a") is BoardResult.Rejected)
        assertEquals(Stage.DONE, b.stageOf("c"))
        assertTrue(b.items.value.first { it.id == "c" }.blockedBy.isEmpty())
    }

    @Test
    fun reopeningABlockerOfADoneItemIsRefused() {
        val b = board()
        assertEquals(BoardResult.Ok, b.move("a", Stage.DONE))
        assertEquals(BoardResult.Ok, b.move("b", Stage.DONE))
        val result = b.move("a", Stage.REVIEW)
        assertTrue(result is BoardResult.Rejected)
        assertTrue((result as BoardResult.Rejected).reason.contains("Beta"))
        assertEquals(Stage.DONE, b.stageOf("a"))
    }

    @Test
    fun blockerCanBeReopenedOnceItsDoneDependantIsReopened() {
        val b = board()
        b.move("a", Stage.DONE)
        b.move("b", Stage.DONE)
        assertEquals(BoardResult.Ok, b.move("b", Stage.REVIEW))
        assertEquals(BoardResult.Ok, b.move("a", Stage.IN_PROGRESS))
        assertEquals(Stage.IN_PROGRESS, b.stageOf("a"))
    }

    @Test
    fun reopeningADoneItemWithOnlyOpenDependantsIsAllowed() {
        val b = board()
        b.move("a", Stage.DONE)
        assertEquals(BoardResult.Ok, b.move("a", Stage.BACKLOG))
    }

    @Test
    fun addItemNeverReusesAnExistingId() {
        val b = ExecutionBoard(projects, items + WorkItem("w1000", "p", "Seeded", Stage.BACKLOG)) { 1L }
        val added = b.addItem("p", "New")!!
        assertTrue(added.id != "w1000")
        val ids = b.items.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun activityLogIsCapped() {
        val b = board()
        repeat(ExecutionBoard.MAX_ACTIVITY + 50) { b.addItem("p", "Item $it") }
        assertEquals(ExecutionBoard.MAX_ACTIVITY, b.activity.value.size)
        assertEquals("Added \"Item ${ExecutionBoard.MAX_ACTIVITY + 49}\"", b.activity.value.first().message)
    }

    @Test
    fun resetRestoresTheStartingBoardAndClearsActivity() {
        val b = board()
        b.advance("a")
        val added = b.addItem("p", "Private task")
        b.removeItem("c")

        b.reset()

        assertEquals(items, b.items.value)
        assertEquals(projects, b.projects.value)
        assertTrue(b.activity.value.isEmpty())
        // Id numbering restarts, so the first new item gets the same id as before the reset.
        assertEquals(added?.id, b.addItem("p", "Next")?.id)
    }
}
