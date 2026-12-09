package com.infinitum.metatron

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.ai.AiClient
import com.infinitum.core.ai.AiReply
import com.infinitum.core.ai.ChatMessage
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap
import com.infinitum.core.wallet.TokenBalance
import com.infinitum.core.wallet.totalFiatUsd
import com.infinitum.core.wallet.WalletRepository
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme


@Composable
fun DashboardScreen(wallet: WalletRepository) {
    val holdings by produceState<List<TokenBalance>>(initialValue = emptyList(), wallet) {
        wallet.balances().collect { value = it }
    }
    val totalUsd = holdings.totalFiatUsd()
    val running = MetatronRules.demoCommands.count { it.running }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Dashboard")
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                InfinitumMetricCard(
                    label = "Portfolio",
                    value = "$" + "%,.0f".format(totalUsd),
                    caption = "${holdings.size} holdings",
                    modifier = Modifier.weight(1f),
                )
                InfinitumMetricCard(
                    label = "Commands",
                    value = "$running running",
                    caption = "${MetatronRules.demoCommands.size} configured",
                    modifier = Modifier.weight(1f),
                )
            }
            InfinitumMetricCard(
                label = "Status",
                value = "All systems nominal",
                caption = "Demo data. Live backends are not connected in this build.",
                modifier = Modifier.fillMaxWidth(),
            )
            Text(text = "Holdings", color = InfinitumColors.Ink, style = MaterialTheme.typography.titleLarge)
            LazyColumn {
                itemsIndexed(holdings, key = { index, it -> "$index-${it.symbol}" }) { _, token ->
                    InfinitumListRow(
                        title = token.name,
                        subtitle = "%.2f %s".format(token.amount, token.symbol),
                        trailing = "$" + "%,.0f".format(token.fiatValueUsd),
                    )
                    InfinitumDivider()
                }
            }
        }
    }
}

@Composable
fun CommandsScreen() {
    val commands = remember { mutableStateListOf(*MetatronRules.demoCommands.toTypedArray()) }
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Commands")
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            items(commands, key = { it.id }) { command ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfinitumListRow(
                        title = command.title,
                        subtitle = command.subtitle,
                        trailing = MetatronRules.statusLabel(command),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val updated = MetatronRules.toggleRunning(commands.toList(), command.id)
                            commands.clear()
                            commands.addAll(updated)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Ink),
                    ) {
                        Text(text = MetatronRules.actionLabel(command), color = InfinitumColors.PaperRaised)
                    }
                }
                InfinitumDivider()
            }
        }
    }
}

@Composable
fun AssistantScreen(assistant: AiClient) {
    val scope = rememberCoroutineScope()
    val transcript = remember { mutableStateListOf<ChatMessage>() }
    var draft by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Assistant")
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
                placeholder = { Text("Ask Metatron") },
                singleLine = true,
                keyboardOptions = KeyboardOptions.Default,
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
                            val reply: AiReply? = MetatronRules.safeReply(assistant, transcript.toList())
                            if (reply != null) {
                                transcript += ChatMessage(ChatMessage.Role.ASSISTANT, reply.text)
                            } else {
                                // The assistant failed: take the message back so it can be sent again.
                                transcript.remove(sent)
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
fun SettingsScreen(container: MetatronContainer) {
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
