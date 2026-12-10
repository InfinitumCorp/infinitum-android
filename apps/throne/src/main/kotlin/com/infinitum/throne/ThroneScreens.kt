package com.infinitum.throne

import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** Home grid of commercial Infinitum apps. Tiles open only when the app is installed. */
@Composable
fun ThroneHomeScreen(settingsStore: ThroneSettingsStore) {
    val context = LocalContext.current
    val columns = ThroneRules.gridColumns(LocalConfiguration.current.screenWidthDp)
    var settings by remember { mutableStateOf(settingsStore.load()) }
    // Re-checked on every resume so an app installed or removed in another screen shows up at once.
    var installed by remember { mutableStateOf(installedCatalogPackages(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installed = installedCatalogPackages(context)
    }
    val tiles = ThroneRules.visibleTiles(ThroneRules.catalog, settings)

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "THRONE][OS")
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tiles) { tile ->
                val launchable = ThroneRules.isLaunchable(tile, installed)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = launchable) {
                            launchTile(context, tile.packageName)
                        }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = tile.label.first().toString(), color = InfinitumColors.Accent)
                    Text(
                        text = tile.label,
                        color = if (launchable) InfinitumColors.Ink else InfinitumColors.Slate,
                    )
                    Text(
                        text = if (launchable) "Open" else "Not installed",
                        color = InfinitumColors.Slate,
                    )
                }
            }
        }
    }
}

/** Per-tile visibility and the VPN preference. Nothing here changes the system in this test build. */
@Composable
fun ThroneSettingsScreen(container: ThroneContainer) {
    val store = container.settings
    var settings by remember { mutableStateOf(store.load()) }

    fun update(next: ThroneSettings) {
        settings = next
        store.save(next)
    }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            InfinitumTopBar(title = "Settings")
            Text(
                text = "Choose which tiles show on the grid. The VPN switch records a preference only.",
                color = InfinitumColors.Slate,
            )
            VerticalGap(8)
        }
        items(ThroneRules.catalog) { tile ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = tile.label, color = InfinitumColors.Ink)
                Switch(
                    checked = tile.id !in settings.hiddenTileIds,
                    onCheckedChange = {
                        update(ThroneRules.toggleHidden(settings, tile.id, ThroneRules.catalog.map { t -> t.id }.toSet()))
                    },
                )
            }
            InfinitumDivider()
        }
        item {
            VerticalGap(12)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Prefer VPN (not enforced)", color = InfinitumColors.Ink)
                Switch(
                    checked = settings.vpnPreferred,
                    onCheckedChange = { update(settings.copy(vpnPreferred = it)) },
                )
            }
            VerticalGap(16)
            OutlinedButton(onClick = { container.auth.signOut() }) {
                Text(text = "Sign out", color = InfinitumColors.Ink)
            }
        }
    }
}

/** What this build is, and what it deliberately does not do yet. */
@Composable
fun ThroneAboutScreen(settingsStore: ThroneSettingsStore) {
    val settings = remember { settingsStore.load() }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        InfinitumTopBar(title = "About")
        VerticalGap(8)
        Text(text = "THRONE][OS test components, version 0.1.0.", color = InfinitumColors.Ink)
        VerticalGap(8)
        Text(text = ThroneRules.vpnStatusLine(settings), color = InfinitumColors.Slate)
        VerticalGap(8)
        Text(
            text = "Not a launcher yet: this build does not declare HOME, so it is never the default home screen. " +
                "Tiles are a demo grid of Infinitum apps. No device-wide settings are changed.",
            color = InfinitumColors.Slate,
        )
    }
}

/**
 * Commercial catalog packages that have a launch intent on this device. Explicit <package> queries only.
 * Runs during composition, so a package manager failure (dead binder, vendor ROM exception) marks that
 * one tile "Not installed" instead of crashing THRONE][OS on every launch, the same as [launchTile].
 */
private fun installedCatalogPackages(context: Context): Set<String> =
    ThroneRules.catalog
        .map { it.packageName }
        .filter { pkg ->
            try {
                context.packageManager.getLaunchIntentForPackage(pkg) != null
            } catch (_: RuntimeException) {
                false
            }
        }
        .toSet()

/**
 * Opens [packageName]. The installed set is computed when the grid is shown, so the app may have
 * been uninstalled or disabled since: that case does nothing instead of crashing THRONE][OS.
 */
internal fun launchTile(context: Context, packageName: String): Boolean {
    val intent = try {
        context.packageManager.getLaunchIntentForPackage(packageName)
    } catch (_: RuntimeException) {
        null
    } ?: return false
    return try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
