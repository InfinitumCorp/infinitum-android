package com.infinitum.node

import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.auth.AuthState
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** Share my network. Switching on is refused until the Share my network scope is allowed. Stub: nothing is broadcast. */
@Composable
fun ShareScreen(
    repository: NodeRepository,
    controller: NodeConsentController,
    onOpenSettings: () -> Unit,
) {
    val sharing by repository.sharing.collectAsState()
    val answers by controller.answers.collectAsState()
    val blocker = NodeRules.shareBlocker(answers)

    // Withdrawing consent switches sharing off straight away.
    LaunchedEffect(blocker, sharing.enabled) {
        if (blocker != null && sharing.enabled) {
            repository.setSharing(sharing.copy(enabled = false))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Share")
        if (blocker != null && !sharing.enabled) {
            Text(
                text = "Sharing is off: allow ${blocker.label} in Settings first.",
                color = InfinitumColors.Ink,
            )
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Text("Open Settings")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "Share my network", color = InfinitumColors.Ink)
            Switch(
                checked = sharing.enabled,
                onCheckedChange = { wanted ->
                    val decided = NodeRules.applySharing(sharing, wanted, answers)
                    repository.setSharing(decided)
                },
            )
        }
        Text(
            text = "Guests: ${sharing.maxGuests}",
            color = InfinitumColors.Ink,
        )
        Slider(
            value = sharing.maxGuests.toFloat(),
            onValueChange = { repository.setSharing(sharing.copy(maxGuests = NodeRules.clampGuests(it.roundToInt()))) },
            valueRange = NodeRules.MIN_GUESTS.toFloat()..NodeRules.MAX_GUESTS.toFloat(),
            steps = NodeRules.MAX_GUESTS - NodeRules.MIN_GUESTS - 1,
        )
        Text(
            text = "Cap: ${sharing.capMbps} Mbps",
            color = InfinitumColors.Ink,
        )
        Slider(
            value = sharing.capMbps.toFloat(),
            onValueChange = { repository.setSharing(sharing.copy(capMbps = NodeRules.clampCap(it.roundToInt()))) },
            valueRange = NodeRules.MIN_CAP_MBPS.toFloat()..NodeRules.MAX_CAP_MBPS.toFloat(),
        )
        Text(
            text = "Fair share per guest: ${NodeRules.fairShareMbps(sharing.capMbps, sharing.maxGuests)} Mbps (planning figure only).",
            color = InfinitumColors.Slate,
        )
        Text(
            text = "Stub in this build: no network is broadcast and no guest is connected.",
            color = InfinitumColors.Slate,
        )
    }
}

/** Settings: per-scope consent switches, turn-all-off, account and issuer. */
@Composable
fun NodeSettingsScreen(container: NodeContainer) {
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
            items(NodeScope.entries) { scope ->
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
                        checked = NodeRules.isAllowed(scope, answers),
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
                Text(
                    text = "Analytics: page views only (US region). No identifiers, location or network data are sent.",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
                OutlinedButton(
                    onClick = { container.signOut() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Sign out") }
            }
        }
    }
}
