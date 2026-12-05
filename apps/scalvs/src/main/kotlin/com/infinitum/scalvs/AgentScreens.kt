package com.infinitum.scalvs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar

/** Human-readable label for an agent's run state. */
fun AgentStatus.label(): String = when (this) {
    AgentStatus.RUNNING -> "Running"
    AgentStatus.PAUSED -> "Paused"
    AgentStatus.NEEDS_APPROVAL -> "Needs approval"
}

@Composable
fun AgentsScreen(fleet: AgentFleet) {
    val agents by fleet.agents.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Agents")
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            items(agents, key = { it.id }) { agent ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfinitumListRow(
                        title = agent.name,
                        subtitle = agent.goal,
                        trailing = agent.status.label(),
                        modifier = Modifier.weight(1f),
                    )
                    val needsApproval = agent.status == AgentStatus.NEEDS_APPROVAL
                    Button(
                        enabled = !needsApproval,
                        onClick = { fleet.setPaused(agent.id, paused = agent.status == AgentStatus.RUNNING) },
                        colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
                    ) {
                        Text(
                            text = if (agent.status == AgentStatus.RUNNING) "Pause" else "Resume",
                            color = InfinitumColors.PaperRaised,
                        )
                    }
                }
                InfinitumDivider()
            }
        }
    }
}

@Composable
fun ApprovalsScreen(fleet: AgentFleet) {
    val approvals by fleet.approvals.collectAsState()
    val agents by fleet.agents.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Approvals")
        if (approvals.isEmpty()) {
            Text(
                text = "Nothing waiting. Agents will ask here before any action that needs a person.",
                color = InfinitumColors.Slate,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            items(approvals, key = { it.id }) { request ->
                val agentName = agents.firstOrNull { it.id == request.agentId }?.name ?: request.agentId
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfinitumListRow(
                        title = request.action,
                        subtitle = "$agentName. ${request.detail}",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { fleet.decide(request.id, ApprovalDecision.APPROVED) },
                            colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Accent),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Approve", color = InfinitumColors.AccentInk)
                        }
                        InfinitumSecondaryButton(
                            text = "Deny",
                            onClick = { fleet.decide(request.id, ApprovalDecision.DENIED) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                InfinitumDivider()
            }
        }
    }
}
