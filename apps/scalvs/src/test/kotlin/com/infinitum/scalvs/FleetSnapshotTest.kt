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
}
