package com.infinitum.spectre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

@Composable
fun PipelineScreen(repository: SpectreRepository) {
    val leads by repository.leads.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Pipeline")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    InfinitumMetricCard(
                        label = "Open pipeline",
                        value = SpectreRules.formatCents(SpectreRules.openPipelineCents(leads)),
                        caption = "${leads.count { it.stage.open }} open",
                        modifier = Modifier.weight(1f),
                    )
                    InfinitumMetricCard(
                        label = "Won",
                        value = SpectreRules.formatCents(SpectreRules.wonCents(leads)),
                        caption = "${leads.count { it.stage == Stage.Won }} deals",
                        modifier = Modifier.weight(1f),
                    )
                    InfinitumMetricCard(
                        label = "Win rate",
                        value = SpectreRules.winRatePercent(leads)?.let { "$it%" } ?: "—",
                        caption = "${leads.count { !it.stage.open }} closed",
                        modifier = Modifier.weight(1f),
                    )
                }
                message?.let {
                    VerticalGap(8)
                    Text(text = it, color = InfinitumColors.Slate)
                }
                VerticalGap(8)
            }
            Stage.entries.forEach { stage ->
                val inStage = SpectreRules.sortForDisplay(leads.filter { it.stage == stage })
                item(key = "header-${stage.name}") {
                    Text(
                        text = "${stage.label.uppercase()} · ${inStage.size}",
                        color = InfinitumColors.Slate,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(inStage, key = { it.id }) { lead ->
                    LeadPipelineRow(
                        lead = lead,
                        onAdvance = {
                            SpectreRules.nextStage(lead.stage)?.let { next ->
                                message = applyMove(repository, lead, next)
                            }
                        },
                        onClose = { message = applyMove(repository, lead, Stage.Lost) },
                        onWin = { message = applyMove(repository, lead, Stage.Won) },
                        onReopen = { message = applyMove(repository, lead, Stage.Contacted) },
                    )
                }
            }
        }
    }
}

private fun applyMove(repository: SpectreRepository, lead: Lead, target: Stage): String? =
    when (val result = SpectreRules.move(lead, target)) {
        is MoveResult.Moved -> {
            repository.update(result.lead)
            null
        }
        is MoveResult.Refused -> result.reason
    }

@Composable
private fun LeadPipelineRow(
    lead: Lead,
    onAdvance: () -> Unit,
    onClose: () -> Unit,
    onWin: () -> Unit,
    onReopen: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = lead.name, color = InfinitumColors.Ink)
            Text(text = SpectreRules.formatCents(lead.valueCents), color = InfinitumColors.Accent)
        }
        Text(text = lead.company, color = InfinitumColors.Slate)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (lead.stage.open) {
                SpectreRules.nextStage(lead.stage)?.let { next ->
                    OutlinedButton(onClick = onAdvance) { Text("To ${next.label}") }
                }
                TextButton(onClick = onWin) { Text("Won") }
                TextButton(onClick = onClose) { Text("Lost") }
            } else {
                TextButton(onClick = onReopen) { Text("Reopen") }
            }
        }
    }
}

@Composable
fun ContactsScreen(repository: SpectreRepository) {
    val leads by repository.leads.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var showForm by rememberSaveable { mutableStateOf(false) }

    val visible = SpectreRules.sortForDisplay(leads.filter { SpectreRules.matchesQuery(it, query) })

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            InfinitumTopBar(title = "Contacts")
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search name, company or email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalGap(8)
            if (showForm) {
                NewLeadForm(
                    repository = repository,
                    onDone = { showForm = false },
                )
            } else {
                InfinitumPrimaryButton(text = "Add lead", onClick = { showForm = true })
            }
            VerticalGap(12)
        }
        items(visible, key = { it.id }) { lead ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(text = lead.name, color = InfinitumColors.Ink)
                Text(text = "${lead.company} · ${lead.email}", color = InfinitumColors.Slate)
                Text(text = "${lead.stage.label} · ${SpectreRules.formatCents(lead.valueCents)}", color = InfinitumColors.Accent)
            }
        }
        if (visible.isEmpty()) {
            item { Text(text = "No contacts match this search.", color = InfinitumColors.Slate) }
        }
    }
}

@Composable
private fun NewLeadForm(repository: SpectreRepository, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var company by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Value (USD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
        error?.let { Text(text = it, color = InfinitumColors.Danger) }
        InfinitumPrimaryButton(
            text = "Save lead",
            onClick = {
                val input = NewLeadInput(name, company, email, value, note)
                when (val check = SpectreRules.checkNewLead(input, repository.leads.value, newId())) {
                    is LeadCheck.Ok -> {
                        repository.add(check.draft)
                        onDone()
                    }
                    is LeadCheck.Invalid -> error = check.reason
                }
            },
        )
        TextButton(onClick = onDone) { Text("Cancel") }
    }
}

private fun newId(): String = "lead-" + System.currentTimeMillis().toString(36)

@Composable
fun SpectreSettingsScreen(container: SpectreContainer) {
    val authState by container.auth.state.collectAsState()
    val email = (authState as? AuthState.SignedIn)?.session?.email ?: "Not signed in"

    Column(modifier = Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        InfinitumTopBar(title = "Settings")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Account: $email", color = InfinitumColors.Ink)
            Text(
                text = "CRM data in this build is demo data kept in memory. No CRM server is connected.",
                color = InfinitumColors.Slate,
            )
            Text(text = "Issuer: ${BuildConfig.CUMULUS_ISSUER}", color = InfinitumColors.Slate)
            Text(text = "Analytics: page views and sessions only (Amplitude, US region).", color = InfinitumColors.Slate)
            OutlinedButton(onClick = { container.auth.signOut() }) { Text("Sign out") }
        }
    }
}
