package com.infinitum.cumulus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.SignInScreen
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumListRow
import com.infinitum.core.designsystem.InfinitumMetricCard
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumSecondaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** Top-level destinations. The sign-in route is only reachable while signed out. */
enum class CumulusRoute(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Files("files", "Files"),
    Mail("mail", "Mail"),
    Activity("activity", "Activity"),
    Settings("settings", "Settings");

    companion object {
        val tabs = listOf(Files, Mail, Activity, Settings)
    }
}

@Composable
fun CumulusRoot(container: CumulusContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val backStack by navController.currentBackStackEntryAsState()
    // Null until the NavHost has its first destination (cold start, rotation). The page view waits
    // for it, so a signed-in person does not send a spurious "signin" page view on every start.
    val route = backStack?.destination?.route
    val current = route ?: CumulusRoute.SignIn.path

    // Page views only, per Infinitum analytics rules.
    LaunchedEffect(route) {
        route?.let { container.analytics.pageView(it) }
    }

    LaunchedEffect(signedIn) {
        val target = if (signedIn) CumulusRoute.Files.path else CumulusRoute.SignIn.path
        if (current != target) {
            navController.navigate(target) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        containerColor = InfinitumColors.Paper,
        bottomBar = {
            if (signedIn) CumulusBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = if (signedIn) CumulusRoute.Files.path else CumulusRoute.SignIn.path,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable(CumulusRoute.SignIn.path) {
                SignInScreen(auth = container.auth, productName = "CUMULUS", onSignedIn = {})
            }
            composable(CumulusRoute.Files.path) {
                FilesScreen(drive = container.drive)
            }
            composable(CumulusRoute.Mail.path) {
                MailScreen(mail = container.mail)
            }
            composable(CumulusRoute.Activity.path) {
                DriveActivityScreen(drive = container.drive)
            }
            composable(CumulusRoute.Settings.path) {
                CumulusSettingsScreen(container = container)
            }
        }
    }
}

@Composable
private fun CumulusBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        CumulusRoute.tabs.forEach { route ->
            NavigationBarItem(
                selected = current == route.path,
                onClick = {
                    navController.navigate(route.path) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Text(text = route.label.first().toString()) },
                label = { Text(text = route.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = InfinitumColors.Accent,
                    selectedTextColor = InfinitumColors.Accent,
                    indicatorColor = InfinitumColors.Paper,
                ),
            )
        }
    }
}

@Composable
fun FilesScreen(drive: DriveLibrary) {
    val items by drive.items.collectAsState()
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val folderName = items.firstOrNull { it.id == folderId }?.name ?: "Cumulus Drive"
    val children = drive.childrenOf(folderId)

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = folderName)
        if (folderId != null) {
            InfinitumSecondaryButton(
                text = "Up one level",
                onClick = {
                    folderId = items.firstOrNull { it.id == folderId }?.parentId
                    notice = null
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        notice?.let {
            Text(text = it, color = InfinitumColors.Danger, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(children, key = { it.id }) { item ->
                InfinitumListRow(
                    title = item.name,
                    subtitle = if (item.isFolder) "Folder" else "${item.sizeBytes / 1024} KB",
                    trailing = if (item.isFolder) "Open" else null,
                    // Folder rows promise "Open": a tap enters the folder. Files have no action yet.
                    modifier = Modifier
                        .clickable(enabled = item.isFolder) {
                            folderId = item.id
                            notice = null
                        }
                        .padding(horizontal = 0.dp),
                )
                InfinitumDivider()
            }
        }
        VerticalGap(8)
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfinitumPrimaryButton(
                text = "New folder",
                onClick = {
                    val name = "New folder ${children.count { it.isFolder } + 1}"
                    val result = drive.addFolder(folderId, name)
                    notice = (result as? DriveResult.Rejected)?.reason
                },
            )
        }
        VerticalGap(16)
    }
}

@Composable
fun DriveActivityScreen(drive: DriveLibrary) {
    val log by drive.activity.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Activity")
        if (log.isEmpty()) {
            Text(
                text = "No changes yet. Additions, renames and deletes appear here, newest first.",
                color = InfinitumColors.Slate,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(log) { entry ->
                    InfinitumListRow(title = entry, subtitle = "Cumulus Drive")
                    InfinitumDivider()
                }
            }
        }
    }
}

@Composable
fun CumulusSettingsScreen(container: CumulusContainer) {
    val state by container.auth.state.collectAsState()
    val email = (state as? AuthState.SignedIn)?.session?.email ?: "Signed in"
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfinitumTopBar(title = "Settings")
        InfinitumMetricCard(label = "Account", value = email, caption = "Cumulus ID")
        InfinitumMetricCard(
            label = "Storage",
            value = "${container.drive.usedBytes() / 1024 / 1024} MB of ${container.drive.quotaBytes / 1024 / 1024 / 1024} GB",
            caption = "Demo drive. No real files are read.",
        )
        InfinitumMetricCard(
            label = "Sign-in issuer",
            value = BuildConfig.CUMULUS_ISSUER.removePrefix("https://"),
            caption = "Set cumulus.issuer in gradle properties to use a mirror.",
        )
        VerticalGap(8)
        InfinitumSecondaryButton(text = "Sign out", onClick = { container.auth.signOut() })
    }
}
