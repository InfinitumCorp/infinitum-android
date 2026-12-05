package com.infinitum.hrvst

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** First-run consent. Every scope starts OFF; nothing is captured until a scope is saved as "on". */
@Composable
fun HrvstConsentScreen(controller: HrvstConsentController) {
    val draft = remember {
        mutableStateMapOf<CaptureScope, Boolean>().apply {
            CaptureScope.entries.forEach { put(it, false) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Your consent")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "HRVST only captures what you allow here. Every switch starts off. Change them any time in Settings.",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
            }
            items(CaptureScope.entries) { scope ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(text = scope.label, color = InfinitumColors.Ink)
                        Text(text = scope.explanation, color = InfinitumColors.Slate)
                    }
                    Switch(
                        checked = draft[scope] == true,
                        onCheckedChange = { draft[scope] = it },
                    )
                }
                InfinitumDivider()
            }
            item {
                VerticalGap(16)
                InfinitumPrimaryButton(
                    text = "Save choices",
                    onClick = { controller.saveAll(draft.toMap()) },
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalGap(16)
            }
        }
    }
}

/** Review queue for captures. Reads only the repository; nothing is uploaded from here. */
@Composable
fun ReviewScreen(repository: CaptureRepository) {
    val captures by repository.captures.collectAsState()
    var filter by remember { mutableStateOf(ReviewFilter.All) }
    val visible = HrvstRules.visible(captures, filter)
    val counts = HrvstRules.counts(captures)

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Review")
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReviewFilter.entries.forEach { option ->
                OutlinedButton(onClick = { filter = option }) {
                    Text(text = option.label, color = if (filter == option) InfinitumColors.Accent else InfinitumColors.Ink)
                }
            }
        }
        Text(
            text = "New ${counts[ReviewStatus.New] ?: 0} · Keep ${counts[ReviewStatus.Keep] ?: 0} · Discard ${counts[ReviewStatus.Discard] ?: 0}",
            color = InfinitumColors.Slate,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(visible, key = { it.id }) { capture ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(text = capture.title, color = InfinitumColors.Ink)
                    val duration = HrvstRules.formatDuration(capture.durationSeconds)
                    Text(
                        text = listOfNotNull(capture.kind.label, capture.capturedAt, duration.ifBlank { null }, capture.place)
                            .joinToString(" · "),
                        color = InfinitumColors.Slate,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ReviewStatus.Keep, ReviewStatus.Discard).forEach { status ->
                            OutlinedButton(onClick = { repository.setStatus(capture.id, status) }) {
                                Text(text = status.label)
                            }
                        }
                        Text(text = capture.status.label, color = InfinitumColors.Accent)
                    }
                }
                InfinitumDivider()
            }
        }
    }
}

/** Capture panel. Blocked until the glasses camera scope is allowed; shows the reason on screen. */
@Composable
fun CaptureScreen(
    repository: CaptureRepository,
    controller: HrvstConsentController,
    onOpenSettings: () -> Unit,
) {
    val answers by controller.answers.collectAsState()
    val blocker = HrvstRules.captureBlocker(answers)

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Capture")
        if (blocker != null) {
            Text(
                text = "Capture is off: allow ${blocker.label} in Settings first.",
                color = InfinitumColors.Ink,
            )
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Open Settings")
            }
        } else {
            Text(
                text = "Glasses are not connected in this build. Captures below are stubs.",
                color = InfinitumColors.Slate,
            )
            InfinitumPrimaryButton(
                text = "Add stub photo",
                onClick = { repository.addStubCapture(CaptureKind.Photo, place = null) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = { repository.addStubCapture(CaptureKind.Clip, place = null) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Add stub clip") }
        }
    }
}

/** Settings: per-scope consent switches, turn-all-off, account and issuer. */
@Composable
fun HrvstSettingsScreen(container: HrvstContainer) {
    val authState by container.auth.state.collectAsState()
    val email = (authState as? AuthState.SignedIn)?.session?.email
    val answers by container.consent.answers.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        InfinitumTopBar(title = "Settings")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "Account: ${email?.takeIf { it.isNotBlank() } ?: "Not signed in"}",
                    color = InfinitumColors.Ink,
                )
                VerticalGap(8)
                Text(text = "Consent (change any time)", color = InfinitumColors.Ink)
            }
            items(CaptureScope.entries) { scope ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(text = scope.label, color = InfinitumColors.Ink)
                        Text(text = scope.explanation, color = InfinitumColors.Slate)
                    }
                    Switch(
                        checked = HrvstRules.isAllowed(scope, answers),
                        onCheckedChange = { container.consent.setAnswer(scope, it) },
                    )
                }
                InfinitumDivider()
            }
            item {
                VerticalGap(8)
                OutlinedButton(
                    onClick = { container.consent.revokeAll() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Turn off all consent") }
                VerticalGap(8)
                Text(text = "Issuer: ${BuildConfig.CUMULUS_ISSUER}", color = InfinitumColors.Slate)
                Text(text = "No analytics in HRVST. Nothing is sent off the device in this build.", color = InfinitumColors.Slate)
                VerticalGap(8)
                OutlinedButton(
                    onClick = { container.auth.signOut() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Sign out") }
            }
        }
    }
}
