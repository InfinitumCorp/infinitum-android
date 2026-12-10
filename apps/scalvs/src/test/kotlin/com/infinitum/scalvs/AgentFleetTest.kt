package com.infinitum.scalvs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentFleetTest {

    private val agents = listOf(
        Agent("a", "Alpha", "goal a", AgentStatus.RUNNING),
        Agent("b", "Beta", "goal b", AgentStatus.NEEDS_APPROVAL),
    )
    private val approvals = listOf(
        ApprovalRequest("r1", "b", "Send email", "detail 1"),
        ApprovalRequest("r2", "b", "Post update", "detail 2"),
    )

    private fun fleet(now: Long = 1_000L) = AgentFleet(agents, approvals) { now }

    private fun AgentFleet.statusOf(id: String) = agents.value.first { it.id == id }.status

    @Test
    fun pauseAndResumeRunningAgent() {
        val f = fleet()
        assertTrue(f.setPaused("a", paused = true))
        assertEquals(AgentStatus.PAUSED, f.statusOf("a"))
        assertTrue(f.setPaused("a", paused = false))
        assertEquals(AgentStatus.RUNNING, f.statusOf("a"))
    }

    @Test
    fun pauseIsNoOpWhenAlreadyInState() {
        val f = fleet()
        assertFalse(f.setPaused("a", paused = false))
        assertTrue(f.activity.value.isEmpty())
    }

    @Test
    fun agentNeedingApprovalCannotBePausedOrResumed() {
        val f = fleet()
        assertFalse(f.setPaused("b", paused = true))
        assertFalse(f.setPaused("b", paused = false))
        assertEquals(AgentStatus.NEEDS_APPROVAL, f.statusOf("b"))
    }

    @Test
    fun unknownAgentIsRejected() {
        assertFalse(fleet().setPaused("zzz", paused = true))
    }

    @Test
    fun agentStaysBlockedUntilEveryRequestIsDecided() {
        val f = fleet()
        assertTrue(f.decide("r1", ApprovalDecision.APPROVED))
        assertEquals(AgentStatus.NEEDS_APPROVAL, f.statusOf("b"))
        assertTrue(f.decide("r2", ApprovalDecision.APPROVED))
        assertEquals(AgentStatus.RUNNING, f.statusOf("b"))
        assertTrue(f.approvals.value.isEmpty())
    }

    @Test
    fun denyingLastRequestPausesAgent() {
        val f = fleet()
        f.decide("r1", ApprovalDecision.DENIED)
        f.decide("r2", ApprovalDecision.DENIED)
        assertEquals(AgentStatus.PAUSED, f.statusOf("b"))
    }

    @Test
    fun unknownApprovalIsRejected() {
        assertFalse(fleet().decide("nope", ApprovalDecision.APPROVED))
    }

    @Test
    fun activityIsNewestFirstWithAgentAndTimestamp() {
        var now = 1_000L
        val f = AgentFleet(agents, approvals) { now }
        f.setPaused("a", paused = true)
        now = 2_000L
        f.decide("r1", ApprovalDecision.DENIED)
        val log = f.activity.value
        assertEquals(2, log.size)
        assertEquals("Denied: Send email", log[0].message)
        assertEquals(2_000L, log[0].timestampMillis)
        assertEquals("Paused by operator", log[1].message)
        assertEquals("a", log[1].agentId)
    }

    @Test
    fun backendRequestMovesAgentToNeedsApproval() {
        val f = fleet()
        assertTrue(f.requestApproval(ApprovalRequest("r3", "a", "Deploy", "to staging")))
        assertEquals(AgentStatus.NEEDS_APPROVAL, f.statusOf("a"))
        assertEquals(1, f.pendingFor("a").size)
    }

    @Test
    fun duplicateOrOrphanRequestIsRejected() {
        val f = fleet()
        assertFalse(f.requestApproval(ApprovalRequest("r1", "b", "Dup", "")))
        assertFalse(f.requestApproval(ApprovalRequest("r9", "missing", "Orphan", "")))
    }

    @Test
    fun approvalDoesNotResumeAnAgentTheOperatorPaused() {
        val f = fleet()
        assertTrue(f.setPaused("a", paused = true))
        assertTrue(f.requestApproval(ApprovalRequest("r9", "a", "Deploy", "detail")))
        assertEquals(AgentStatus.NEEDS_APPROVAL, f.statusOf("a"))
        assertTrue(f.decide("r9", ApprovalDecision.APPROVED))
        assertEquals(AgentStatus.PAUSED, f.statusOf("a"))
        // The next round for the now-resumed agent approves back to running as usual.
        assertTrue(f.setPaused("a", paused = false))
        assertTrue(f.requestApproval(ApprovalRequest("r10", "a", "Deploy", "detail")))
        assertTrue(f.decide("r10", ApprovalDecision.APPROVED))
        assertEquals(AgentStatus.RUNNING, f.statusOf("a"))
    }

    @Test
    fun activityLogKeepsOnlyTheNewestEntries() {
        val f = fleet()
        repeat(AgentFleet.MAX_ACTIVITY + 51) { i ->
            assertTrue(f.setPaused("a", paused = i % 2 == 0))
        }
        val log = f.activity.value
        assertEquals(AgentFleet.MAX_ACTIVITY, log.size)
        // 251 changes: the newest (#250) is a pause, the oldest kept (#51) is a resume.
        assertEquals("Paused by operator", log.first().message)
        assertEquals("Resumed by operator", log.last().message)
    }

    @Test
    fun resetRestoresTheStartingFleetAndClearsActivity() {
        val f = fleet()
        f.setPaused("a", paused = true)
        f.decide("r1", ApprovalDecision.APPROVED)

        f.reset()

        assertEquals(agents, f.agents.value)
        assertEquals(approvals, f.approvals.value)
        assertTrue(f.activity.value.isEmpty())
    }
}
