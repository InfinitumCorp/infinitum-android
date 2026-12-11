package com.infinitum.fabric

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumTopBar

@Composable
fun ChatsScreen(repository: FabricRepository) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val conversations = remember { mutableStateListOf<Conversation>().apply { addAll(repository.conversations()) } }
    val selected = conversations.firstOrNull { it.id == selectedId }

    if (selected == null) {
        ConversationList(conversations = conversations, onOpen = { selectedId = it.id })
    } else {
        ThreadView(
            conversation = selected,
            onBack = { selectedId = null },
            onSend = { draft ->
                val updated = repository.send(selected.id, draft, System.currentTimeMillis())
                if (updated != null) {
                    // Re-read so the list keeps the repository's newest-first order (the same
                    // order a fresh visit to this tab shows), not the order from before the send.
                    conversations.clear()
                    conversations.addAll(repository.conversations())
                }
                updated != null
            },
        )
    }
}

@Composable
private fun ConversationList(conversations: List<Conversation>, onOpen: (Conversation) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Chats")
        if (conversations.isEmpty()) {
            Text(
                text = "No conversations yet.",
                color = InfinitumColors.Slate,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(conversations, key = { it.id }) { conversation ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(conversation) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = conversation.title,
                            fontWeight = FontWeight.SemiBold,
                            color = InfinitumColors.Ink,
                            modifier = Modifier.weight(1f),
                        )
                        if (conversation.unread > 0) {
                            Text(text = "${conversation.unread}", color = InfinitumColors.Accent, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        text = conversation.preview.ifBlank { "No messages yet" },
                        color = InfinitumColors.Slate,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                }
                InfinitumDivider()
            }
        }
    }
}

@Composable
private fun ThreadView(
    conversation: Conversation,
    onBack: () -> Unit,
    onSend: (String) -> Boolean,
) {
    var draft by rememberSaveable(conversation.id) { mutableStateOf("") }
    var error by remember(conversation.id) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = conversation.title)
        OutlinedButton(onClick = onBack, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Back to chats") }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(conversation.messages, key = { it.id }) { message ->
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalAlignment = if (message.fromMe) Alignment.End else Alignment.Start,
                ) {
                    Text(
                        text = message.text,
                        color = if (message.fromMe) InfinitumColors.AccentInk else InfinitumColors.Ink,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
        error?.let { Text(text = it, color = InfinitumColors.Danger, modifier = Modifier.padding(horizontal = 16.dp)) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it; error = null },
                placeholder = { Text("Message") },
                modifier = Modifier.weight(1f),
                singleLine = false,
            )
            Button(
                onClick = {
                    val problem = FabricRules.draftError(draft)
                    if (problem != null) {
                        error = problem
                    } else if (onSend(draft)) {
                        draft = ""
                    } else {
                        error = "Message could not be sent."
                    }
                },
                modifier = Modifier.padding(start = 8.dp),
            ) { Text("Send") }
        }
    }
}

@Composable
fun CallsScreen() {
    var state by remember { mutableStateOf<CallState>(CallState.Idle) }

    Column(modifier = Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        InfinitumTopBar(title = "Calls")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Voice and video are UI stubs. No audio or camera is captured in this build.",
                color = InfinitumColors.Slate,
            )
            Text(text = describeCall(state), color = InfinitumColors.Ink, fontWeight = FontWeight.SemiBold)
            when (val s = state) {
                CallState.Idle -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { state = CallRules.start("Product team", video = false) }) { Text("Voice call") }
                    OutlinedButton(onClick = { state = CallRules.start("Product team", video = true) }) { Text("Video call") }
                }
                is CallState.Ringing -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { state = CallRules.accept(s) }) { Text("Accept") }
                    OutlinedButton(onClick = { state = CallRules.decline(s) }) { Text("Decline") }
                }
                is CallState.Connected -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { state = CallRules.toggleMute(s) }) {
                            Text(if (s.muted) "Unmute" else "Mute")
                        }
                        if (s.video) {
                            OutlinedButton(onClick = { state = CallRules.toggleCamera(s) }) {
                                Text(if (s.cameraOn) "Camera off" else "Camera on")
                            }
                        }
                    }
                    Button(onClick = { state = CallRules.hangUp(s) }) { Text("Hang up") }
                }
                is CallState.Ended -> OutlinedButton(onClick = { state = CallState.Idle }) { Text("Back to calls") }
            }
        }
    }
}

private fun describeCall(state: CallState): String = when (state) {
    CallState.Idle -> "No active call."
    is CallState.Ringing -> "Ringing ${state.peer} (${if (state.video) "video" else "voice"})"
    is CallState.Connected -> "Connected with ${state.peer}${if (state.muted) ", muted" else ""}"
    is CallState.Ended -> "Call with ${state.peer} ended"
}

@Composable
fun FabricSettingsScreen(container: FabricContainer) {
    Column(modifier = Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        InfinitumTopBar(title = "Settings")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Messages in this build stay on this device. They are not encrypted end to end and are not sent to any server.",
                color = InfinitumColors.Slate,
            )
            Text(
                text = "Issuer: ${BuildConfig.CUMULUS_ISSUER}",
                color = InfinitumColors.Slate,
            )
            Text(
                text = "Analytics: page views and sessions only (Amplitude, US region).",
                color = InfinitumColors.Slate,
            )
            OutlinedButton(onClick = { container.signOut() }) { Text("Sign out") }
        }
    }
}
