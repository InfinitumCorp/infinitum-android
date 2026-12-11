package com.infinitum.scalvs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FleetSnapshotTest {

    private fun reload(fleet: AgentFleet): AgentFleet =
        AgentFleet().also { FleetSnapshot.restore(FleetSnapshot.encode(fleet), it) }

    @Test
    fun decisionsAndActivitySurviveARoundTrip() {
        val fleet = AgentFleet(clock = { 42L })
        fleet.decide("appr-1", ApprovalDecision.DENIED)
        fleet.setPaused("research", true)

        val restored = reload(fleet)

        assertEquals(fleet.agents.value, restored.agents.value)
        assertEquals(emptyList<ApprovalRequest>(), restored.approvals.value)
        assertEquals(fleet.activity.value, restored.activity.value)
    }

    @Test
    fun anOperatorPauseStillHoldsAfterARestart() {
        val fleet = AgentFleet()
        fleet.requestApproval(ApprovalRequest("appr-2", "finance", "Pay a bill", "Demo."))

        val restored = reload(fleet)
        restored.decide("appr-2", ApprovalDecision.APPROVED)

        assertEquals(AgentStatus.PAUSED, restored.agents.value.first { it.id == "finance" }.status)
    }

    @Test
    fun damagedDataThrowsAndLeavesTheFleetAlone() {
        val fleet = AgentFleet()
        val before = fleet.agents.value
        val agent = """{"id":"a","name":"n","goal":"g","status":"RUNNING"}"""
        listOf(
            "not json",
            "{}",
            """{"version":2}""",
            """{"version":1,"agents":[$agent,$agent],"approvals":[],"activity":[],"pausedBeforeApproval":[]}""",
            """{"version":1,"agents":[${agent.replace("RUNNING", "GONE")}],"approvals":[],"activity":[],"pausedBeforeApproval":[]}""",
        ).forEach { bad ->
            assertThrows(bad, Exception::class.java) { FleetSnapshot.restore(bad, fleet) }
        }
        assertEquals(before, fleet.agents.value)
    }

    @Test
    fun aSnapshotThatBreaksTheApprovalGateIsRefused() {
        fun agent(id: String, status: String) = """{"id":"$id","name":"n","goal":"g","status":"$status"}"""
        fun request(id: String, agentId: String) = """{"id":"$id","agentId":"$agentId","action":"a","detail":"d"}"""
        fun snap(agents: List<String>, approvals: List<String>, paused: List<String> = emptyList()) =
            """{"version":1,"agents":[${agents.joinToString(",")}],"approvals":[${approvals.joinToString(",")}],""" +
                """"activity":[],"pausedBeforeApproval":[${paused.joinToString(",") { "\"$it\"" }}]}"""

        val fleet = AgentFleet()
        FleetSnapshot.restore(snap(listOf(agent("a", "NEEDS_APPROVAL"), agent("b", "RUNNING")), listOf(request("r", "a")), listOf("a")), fleet)
        assertEquals(listOf("a", "b"), fleet.agents.value.map { it.id })
        val before = fleet.agents.value

        listOf(
            // A request nobody decided, but the agent is running.
            snap(listOf(agent("a", "RUNNING")), listOf(request("r", "a"))),
            // Waiting on nothing: could never be paused, resumed or approved.
            snap(listOf(agent("a", "NEEDS_APPROVAL")), emptyList()),
            // A request for an agent that does not exist.
            snap(listOf(agent("a", "RUNNING")), listOf(request("r", "ghost"))),
            // A paused marker for an agent that is not waiting.
            snap(listOf(agent("a", "RUNNING")), emptyList(), listOf("a")),
        ).forEach { bad ->
            assertThrows(bad, IllegalArgumentException::class.java) { FleetSnapshot.restore(bad, fleet) }
        }
        assertEquals(before, fleet.agents.value)
    }

    @Test
    fun aJsonNullAgentIdIsAWorkforceWideEntry() {
        val fleet = AgentFleet()
        FleetSnapshot.restore(
            """{"version":1,"agents":[],"approvals":[],"activity":[{"at":1,"agentId":null,"message":"m"}],"pausedBeforeApproval":[]}""",
            fleet,
        )
        assertEquals(listOf(ActivityEntry(1, null, "m")), fleet.activity.value)
    }
}
