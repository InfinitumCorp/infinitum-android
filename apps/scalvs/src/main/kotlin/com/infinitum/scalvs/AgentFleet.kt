package com.infinitum.scalvs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Run state of one agent in the workforce. */
enum class AgentStatus { RUNNING, PAUSED, NEEDS_APPROVAL }

/** An AI agent the user controls. [goal] is a plain-language mission statement. */
data class Agent(
    val id: String,
    val name: String,
    val goal: String,
    val status: AgentStatus,
)

/** An action an agent wants to take that a human must approve before it runs. */
data class ApprovalRequest(
    val id: String,
    val agentId: String,
    val action: String,
    val detail: String,
)

enum class ApprovalDecision { APPROVED, DENIED }

/** One line in the activity log. [agentId] is null for workforce-wide events. */
data class ActivityEntry(
    val timestampMillis: Long,
    val agentId: String?,
    val message: String,
)

/**
 * In-memory agent workforce: pause and resume agents, and decide approvals.
 * Pure Kotlin with no Android types, so the control rules are unit-tested on the JVM.
 *
 * Rules:
 * - An agent that needs approval cannot be paused or resumed until every request for it is decided.
 * - Approving the last open request resumes the agent. Denying it pauses the agent, so the
 *   refused action never runs on its own.
 * - An agent the operator had paused before it asked for approval goes back to paused after the
 *   last request is decided, so an approval never overrides a deliberate pause.
 */
class AgentFleet(
    initialAgents: List<Agent> = DemoWorkforce.agents,
    initialApprovals: List<ApprovalRequest> = DemoWorkforce.approvals,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val startAgents = initialAgents
    private val startApprovals = initialApprovals
    private val agentsState = MutableStateFlow(initialAgents)
    private val approvalsState = MutableStateFlow(initialApprovals)
    private val activityState = MutableStateFlow<List<ActivityEntry>>(emptyList())

    /** Agents that were PAUSED when their current round of approval requests began. */
    private val pausedBeforeApproval = mutableSetOf<String>()

    val agents: StateFlow<List<Agent>> = agentsState.asStateFlow()
    val approvals: StateFlow<List<ApprovalRequest>> = approvalsState.asStateFlow()
    val activity: StateFlow<List<ActivityEntry>> = activityState.asStateFlow()

    /**
     * Back to the fleet this one was built with: every pause, decision, new request and activity
     * line is dropped. Called on sign-out so the next person on this device starts clean.
     */
    fun reset() {
        agentsState.value = startAgents
        approvalsState.value = startApprovals
        activityState.value = emptyList()
        pausedBeforeApproval.clear()
    }

    /** Agents that go back to PAUSED once their open requests are decided. Saved with the fleet. */
    fun pausedWhileWaiting(): Set<String> = pausedBeforeApproval.toSet()

    /** Replaces the whole fleet with a saved copy. */
    fun restore(
        agents: List<Agent>,
        approvals: List<ApprovalRequest>,
        activity: List<ActivityEntry>,
        pausedWhileWaiting: Set<String>,
    ) {
        pausedBeforeApproval.clear()
        pausedBeforeApproval.addAll(pausedWhileWaiting)
        agentsState.value = agents
        approvalsState.value = approvals
        activityState.value = activity.take(MAX_ACTIVITY)
    }

    /**
     * Pauses ([paused] = true) or resumes ([paused] = false) an agent.
     * Returns false when the agent does not exist, is waiting for approval, or is already in that state.
     */
    fun setPaused(agentId: String, paused: Boolean): Boolean {
        val agent = agentsState.value.firstOrNull { it.id == agentId } ?: return false
        if (agent.status == AgentStatus.NEEDS_APPROVAL) return false
        val target = if (paused) AgentStatus.PAUSED else AgentStatus.RUNNING
        if (agent.status == target) return false
        updateAgent(agentId) { it.copy(status = target) }
        log(agentId, if (paused) "Paused by operator" else "Resumed by operator")
        return true
    }

    /** Records a decision on an approval request. Returns false if the request id is unknown. */
    fun decide(approvalId: String, decision: ApprovalDecision): Boolean {
        val request = approvalsState.value.firstOrNull { it.id == approvalId } ?: return false
        approvalsState.value = approvalsState.value.filterNot { it.id == approvalId }

        val stillWaiting = approvalsState.value.any { it.agentId == request.agentId }
        if (!stillWaiting) {
            val wasPaused = pausedBeforeApproval.remove(request.agentId)
            val next = if (decision == ApprovalDecision.APPROVED && !wasPaused) AgentStatus.RUNNING else AgentStatus.PAUSED
            updateAgent(request.agentId) { it.copy(status = next) }
        }
        val verb = if (decision == ApprovalDecision.APPROVED) "Approved" else "Denied"
        log(request.agentId, "$verb: ${request.action}")
        return true
    }

    /** Adds a new approval request and marks the agent as waiting. Used by the backend when an agent asks. */
    fun requestApproval(request: ApprovalRequest): Boolean {
        val agent = agentsState.value.firstOrNull { it.id == request.agentId } ?: return false
        if (approvalsState.value.any { it.id == request.id }) return false
        approvalsState.value = approvalsState.value + request
        if (agent.status == AgentStatus.PAUSED) pausedBeforeApproval += agent.id
        if (agent.status != AgentStatus.NEEDS_APPROVAL) {
            updateAgent(request.agentId) { it.copy(status = AgentStatus.NEEDS_APPROVAL) }
        }
        log(request.agentId, "Requested approval: ${request.action}")
        return true
    }

    fun pendingFor(agentId: String): List<ApprovalRequest> =
        approvalsState.value.filter { it.agentId == agentId }

    private fun updateAgent(agentId: String, transform: (Agent) -> Agent) {
        agentsState.value = agentsState.value.map { if (it.id == agentId) transform(it) else it }
    }

    private fun log(agentId: String?, message: String) {
        activityState.value = (listOf(ActivityEntry(clock(), agentId, message)) + activityState.value)
            .take(MAX_ACTIVITY)
    }

    companion object {
        /** Newest entries kept in the activity log, so a long session cannot grow it without bound. */
        const val MAX_ACTIVITY = 200
    }
}

/** Demo workforce for UI work. No live agent backend is connected in this build. */
object DemoWorkforce {
    val agents = listOf(
        Agent("research", "Research agent", "Track public filings for the grant pipeline", AgentStatus.RUNNING),
        Agent("outreach", "Outreach agent", "Draft approved follow-ups for open leads", AgentStatus.NEEDS_APPROVAL),
        Agent("ops", "Ops agent", "Watch build and deploy status across Infinitum apps", AgentStatus.RUNNING),
        Agent("finance", "Finance agent", "Summarise bills and holds for the weekly review", AgentStatus.PAUSED),
    )

    val approvals = listOf(
        ApprovalRequest(
            id = "appr-1",
            agentId = "outreach",
            action = "Send follow-up email",
            detail = "One message to a lead who asked for pricing. Copy is in the draft queue.",
        ),
    )
}
