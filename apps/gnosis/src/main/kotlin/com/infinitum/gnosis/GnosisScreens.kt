package com.infinitum.gnosis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

@Composable
fun OverviewScreen(repository: GnosisRepository) {
    val findings by repository.findings.collectAsState()
    val score = GnosisRules.score(findings)
    val tier = GnosisRules.tier(score)
    val open = findings.count { it.status.open }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Overview")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    InfinitumMetricCard(
                        label = "Exposure score",
                        value = "$score / 100",
                        caption = tier.label,
                        modifier = Modifier.weight(1f),
                    )
                    InfinitumMetricCard(
                        label = "Open findings",
                        value = open.toString(),
                        caption = "of ${findings.size} checked",
                        modifier = Modifier.weight(1f),
                    )
                }
                VerticalGap(12)
                Text(text = "Open by severity", color = InfinitumColors.Ink)
                VerticalGap(4)
            }
            items(GnosisRules.openBySeverity(findings)) { (severity, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = severity.label, color = InfinitumColors.InkSoft)
                    Text(text = count.toString(), color = InfinitumColors.Ink)
                }
                InfinitumDivider()
            }
            item {
                VerticalGap(12)
                Text(
                    text = "Checks run on this device and on your own accounts only. Breach lookups stay off until you turn them on in Settings.",
                    color = InfinitumColors.Slate,
                )
            }
        }
    }
}

@Composable
fun FindingsScreen(repository: GnosisRepository) {
    val findings by repository.findings.collectAsState()
    val queue = GnosisRules.openQueue(findings)
    val closed = findings.filterNot { it.status.open }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Findings")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(text = "To fix (${queue.size})", color = InfinitumColors.Ink)
                VerticalGap(4)
            }
            items(queue, key = { it.id }) { finding ->
                FindingRow(finding = finding, onAction = {
                    repository.setStatus(finding.id, GnosisRules.nextStatus(finding.status))
                })
            }
            if (closed.isNotEmpty()) {
                item {
                    VerticalGap(12)
                    Text(text = "Closed (${closed.size})", color = InfinitumColors.Ink)
                    VerticalGap(4)
                }
                items(closed, key = { it.id }) { finding ->
                    FindingRow(finding = finding, onAction = {
                        repository.setStatus(finding.id, GnosisRules.nextStatus(finding.status))
                    })
                }
            }
        }
    }
}

@Composable
private fun FindingRow(finding: Finding, onAction: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(text = finding.title, color = InfinitumColors.Ink)
                Text(
                    text = "${finding.area.label} · ${finding.severity.label} · ${finding.status.label}",
                    color = InfinitumColors.Slate,
                )
            }
            TextButton(onClick = onAction) { Text(GnosisRules.actionLabel(finding.status)) }
        }
        if (finding.status.open) {
            Text(text = finding.advice, color = InfinitumColors.Slate)
        }
        InfinitumDivider()
    }
}

@Composable
fun GnosisSettingsScreen(container: GnosisContainer) {
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val email = (authState as? AuthState.SignedIn)?.session?.email ?: "Not signed in"
    val consent by container.breachConsent.collectAsState()
    val breachOn = GnosisRules.canRunBreachLookup(consentGranted = consent, signedIn = signedIn)

    Column(modifier = Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        InfinitumTopBar(title = "Settings")
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Account: $email", color = InfinitumColors.Ink)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(text = "Breach lookups", color = InfinitumColors.Ink)
                    Text(
                        text = "Sends your email address to a breach index. Off until you agree. Status: ${if (breachOn) "on" else "off"}.",
                        color = InfinitumColors.Slate,
                    )
                }
                Switch(
                    checked = consent,
                    onCheckedChange = { container.breachConsent.value = it },
                    enabled = signedIn,
                )
            }

            Text(
                text = "Demo findings only. No scanner or breach index is connected in this build, and nothing is sent anywhere.",
                color = InfinitumColors.Slate,
            )
            Text(text = "Issuer: ${BuildConfig.CUMULUS_ISSUER}", color = InfinitumColors.Slate)
            Text(text = "Analytics: page views and sessions only (Amplitude, US region).", color = InfinitumColors.Slate)
            OutlinedButton(onClick = { container.auth.signOut() }) { Text("Sign out") }
        }
    }
}
