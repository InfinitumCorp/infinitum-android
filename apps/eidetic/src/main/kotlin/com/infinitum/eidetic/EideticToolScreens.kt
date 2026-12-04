package com.infinitum.eidetic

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/**
 * Identity tools. A tool that needs a scope the person has not allowed is shown locked, with the
 * scope named. Tools here are stubs in this build: they report what they would check, and read nothing.
 */
@Composable
fun ToolsScreen(controller: ConsentController) {
    val answers by controller.answers.collectAsState()
    var lastResult by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Tools")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(IdentityTool.entries) { tool ->
                val blocked = EideticRules.blockingScope(tool, answers)
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(text = tool.label, color = InfinitumColors.Ink)
                            Text(
                                text = if (blocked == null) tool.blurb else "Locked: needs ${blocked.label} consent.",
                                color = InfinitumColors.Slate,
                            )
                        }
                        TextButton(
                            enabled = blocked == null,
                            onClick = { lastResult = runStub(tool) },
                        ) { Text("Run") }
                    }
                }
                InfinitumDivider()
            }
            lastResult?.let { result ->
                item {
                    VerticalGap(12)
                    Text(text = result, color = InfinitumColors.InkSoft)
                }
            }
        }
    }
}

/** Stub results. Nothing is captured, read or sent. */
private fun runStub(tool: IdentityTool): String = when (tool) {
    IdentityTool.ProfileSummary -> "Profile summary: shown on the Identity tab. Nothing new was read."
    IdentityTool.FaceCheck -> "Face check: stub. No camera image was taken in this build."
    IdentityTool.ContactMatch -> "Contact match: stub. No contacts were read in this build."
    IdentityTool.DocumentChecklist -> "Document checklist: stub. No documents were read or uploaded."
}

@Composable
fun EideticSettingsScreen(container: EideticContainer) {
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
                Text(text = "Account: ${EideticRules.maskEmail(email).ifBlank { "Not signed in" }}", color = InfinitumColors.Ink)
                VerticalGap(8)
                Text(text = "Consent (change any time)", color = InfinitumColors.Ink)
            }
            items(ConsentScope.entries) { scope ->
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
                        checked = EideticRules.isAllowed(scope, answers),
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
                Text(text = "Analytics: page views and sessions only (Amplitude, US region).", color = InfinitumColors.Slate)
                Text(
                    text = "Demo facts only. Nothing is sent off the device in this build.",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
                OutlinedButton(
                    onClick = { container.auth.signOut() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Sign out") }
            }
        }
    }
}
