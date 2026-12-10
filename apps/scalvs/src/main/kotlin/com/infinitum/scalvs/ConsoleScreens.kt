package com.infinitum.scalvs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.ChatMessage
import com.infinitum.core.ai.removeLatest
import com.infinitum.core.ai.replyOrNull
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityScreen(fleet: AgentFleet) {
    val entries by fleet.activity.collectAsState()
    val agents by fleet.agents.collectAsState()
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Activity")
        if (entries.isEmpty()) {
            Text(
                text = "No activity yet this session.",
                color = InfinitumColors.Slate,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            items(entries) { entry ->
                val who = entry.agentId?.let { id -> agents.firstOrNull { it.id == id }?.name } ?: "Workforce"
                InfinitumListRow(
                    title = entry.message,
                    subtitle = who,
                    trailing = clock.format(Date(entry.timestampMillis)),
                )
                InfinitumDivider()
            }
        }
    }
}

@Composable
fun ConsoleScreen(assistant: AiClient) {
    val scope = rememberCoroutineScope()
    val transcript = remember { mutableStateListOf<ChatMessage>() }
    var draft by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Console")
        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(transcript) { message ->
                Text(
                    text = message.text,
                    color = if (message.role == ChatMessage.Role.USER) InfinitumColors.Accent else InfinitumColors.Ink,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Give the workforce an instruction") },
                singleLine = true,
            )
            Button(
                enabled = draft.isNotBlank() && !busy,
                onClick = {
                    val text = draft.trim()
                    draft = ""
                    val sent = ChatMessage(ChatMessage.Role.USER, text)
                    transcript += sent
                    busy = true
                    scope.launch {
                        try {
                            val reply = assistant.replyOrNull(transcript.toList())
                            if (reply != null) {
                                transcript += ChatMessage(ChatMessage.Role.ASSISTANT, reply.text)
                            } else {
                                // The assistant failed: take the instruction back so it can be sent again.
                                transcript.removeLatest(sent)
                                if (draft.isEmpty()) draft = text
                            }
                        } finally {
                            busy = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Accent),
            ) {
                Text("Send", color = InfinitumColors.AccentInk)
            }
        }
    }
}

@Composable
fun ScalvsSettingsScreen(container: ScalvsContainer) {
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
            onClick = { container.signOut() },
        )
    }
}
