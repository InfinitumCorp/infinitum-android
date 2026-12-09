package com.infinitum.architect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** Short label for a stage, shown in the board headers. */
fun Stage.title(): String = when (this) {
    Stage.BACKLOG -> "Backlog"
    Stage.IN_PROGRESS -> "In progress"
    Stage.REVIEW -> "Review"
    Stage.DONE -> "Done"
}

@Composable
fun ProjectsScreen(board: ExecutionBoard) {
    val projects by board.projects.collectAsState()
    val workItems by board.items.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Projects")
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            items(projects, key = { it.id }) { project ->
                val progress = board.progressOf(project.id)
                val percent = (progress.fraction * 100).toInt()
                val open = workItems.count { it.projectId == project.id && it.stage != Stage.DONE }
                InfinitumMetricCard(
                    label = project.name,
                    value = "$percent% done",
                    caption = "${project.summary} · $open open",
                )
                VerticalGap(12)
            }
        }
    }
}

@Composable
fun BoardScreen(board: ExecutionBoard) {
    val workItems by board.items.collectAsState()
    val projects by board.projects.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Board")
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text(text = "New item") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val target = projects.firstOrNull()
                    if (target != null && board.addItem(target.id, draft) != null) {
                        draft = ""
                        message = null
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
            ) {
                Text(text = "Add", color = InfinitumColors.PaperRaised)
            }
        }
        message?.let {
            Text(
                text = it,
                color = InfinitumColors.Danger,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            Stage.entries.forEach { stage ->
                val inStage = workItems.filter { it.stage == stage }
                item(key = "header-${stage.name}") {
                    Text(
                        text = "${stage.title()} (${inStage.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = InfinitumColors.Slate,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(inStage, key = { it.id }) { item ->
                    val projectName = projects.firstOrNull { it.id == item.projectId }?.name.orEmpty()
                    val open = board.openBlockers(item)
                    val subtitle = when {
                        open.isNotEmpty() -> "$projectName · waits on ${open.size}"
                        else -> projectName
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InfinitumListRow(
                            title = item.title,
                            subtitle = subtitle,
                            trailing = null,
                            modifier = Modifier.weight(1f),
                        )
                        val next = item.stage.next()
                        InfinitumSecondaryButton(
                            text = if (next != null) "Next" else "Reopen",
                            onClick = {
                                val result = if (next != null) board.advance(item.id) else board.move(item.id, Stage.BACKLOG)
                                message = (result as? BoardResult.Rejected)?.reason
                            },
                        )
                        InfinitumSecondaryButton(
                            text = "Remove",
                            onClick = {
                                message = (board.removeItem(item.id) as? BoardResult.Rejected)?.reason
                            },
                        )
                    }
                    InfinitumDivider()
                }
            }
        }
    }
}

@Composable
fun BoardActivityScreen(board: ExecutionBoard) {
    val log by board.activity.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Activity")
        if (log.isEmpty()) {
            Text(
                text = "No changes yet. Moves and additions appear here, newest first.",
                color = InfinitumColors.Slate,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                itemsIndexed(log, key = { index, it -> "$index-${it.timestampMillis}" }) { _, entry ->
                    InfinitumListRow(
                        title = entry.message,
                        subtitle = "T+${entry.timestampMillis}",
                        trailing = null,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    InfinitumDivider()
                }
            }
        }
    }
}

@Composable
fun ArchitectSettingsScreen(container: ArchitectContainer) {
    val state by container.auth.state.collectAsState()
    val email = (state as? AuthState.SignedIn)?.session?.email ?: "Signed in"
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Settings")
        InfinitumMetricCard(label = "Account", value = email, caption = "Cumulus ID")
        InfinitumMetricCard(
            label = "Sign-in issuer",
            value = BuildConfig.CUMULUS_ISSUER.removePrefix("https://"),
            caption = "Set cumulus.issuer in gradle properties to use a mirror.",
        )
        InfinitumMetricCard(
            label = "Analytics",
            value = if (BuildConfig.AMPLITUDE_API_KEY.isBlank()) "Off (no key)" else "On, US region",
            caption = "Page views and sessions only.",
        )
        VerticalGap(8)
        InfinitumSecondaryButton(
            text = "Sign out",
            onClick = { container.auth.signOut() },
        )
    }
}
