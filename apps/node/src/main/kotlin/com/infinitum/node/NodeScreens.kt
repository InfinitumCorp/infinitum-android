package com.infinitum.node

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** First-run consent. Every scope starts OFF; nothing is scanned or shared until a scope is saved as "on". */
@Composable
fun NodeConsentScreen(controller: NodeConsentController) {
    val draft = remember {
        mutableStateMapOf<NodeScope, Boolean>().apply {
            NodeScope.entries.forEach { put(it, false) }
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
                    text = "Node only scans and shares when you allow it here. Every switch starts off. Change them any time in Settings.",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
            }
            items(NodeScope.entries) { scope ->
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

/** Nearby community networks, strongest first. Empty until Nearby Wi-Fi is allowed. */
@Composable
fun NearbyScreen(repository: NodeRepository, controller: NodeConsentController) {
    val networks by repository.networks.collectAsState()
    val answers by controller.answers.collectAsState()
    val visible = NodeRules.strongestFirst(NodeRules.visibleNetworks(networks, answers))
    val allowed = NodeRules.isAllowed(NodeScope.NearbyWifi, answers)

    // Permission state is re-read after each system prompt answer.
    val context = LocalContext.current
    val sdk = Build.VERSION.SDK_INT
    var permissionCheck by remember { mutableIntStateOf(0) }
    val granted = remember(permissionCheck, sdk) {
        NodePermissions.scanPermissions(sdk)
            .filter { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
            .toSet()
    }
    val missing = NodePermissions.missingForScan(sdk, granted, answers)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionCheck++ }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Nearby")
        if (!allowed) {
            Text(
                text = "Nearby Wi-Fi is off. Allow it in Settings to see community networks.",
                color = InfinitumColors.Slate,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            if (missing.isNotEmpty()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "A Wi-Fi scan needs a permission from Android. It is asked for only because you allowed Nearby Wi-Fi.",
                        color = InfinitumColors.Slate,
                    )
                    VerticalGap(8)
                    InfinitumPrimaryButton(
                        text = "Allow Wi-Fi scan permission",
                        onClick = { permissionLauncher.launch(missing.toTypedArray()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Text(
                text = if (visible.isEmpty()) {
                    "No community networks found yet. Tap Rescan to scan nearby Wi-Fi."
                } else {
                    "Nearby Wi-Fi networks from the last scan."
                },
                color = InfinitumColors.Slate,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(visible, key = { it.id }) { network ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(text = network.name, color = InfinitumColors.Ink)
                        Text(
                            text = "${network.band} · ${NodeRules.signalLabel(network.signalDbm)} (${network.signalDbm} dBm) · " +
                                if (network.secured) "Secured" else "Open",
                            color = InfinitumColors.Slate,
                        )
                    }
                    InfinitumDivider()
                }
            }
        }
        OutlinedButton(
            onClick = { repository.rescan() },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text("Rescan") }
    }
}
