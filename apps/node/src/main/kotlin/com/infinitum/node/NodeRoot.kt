package com.infinitum.node

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.infinitum.core.auth.AuthState
import com.infinitum.core.auth.SignInScreen
import com.infinitum.core.designsystem.InfinitumColors

/**
 * Destinations. Consent is shown right after sign-in until every scope has an answer.
 * Scans and sharing stay behind the consent gate in NodeRules.
 */
enum class NodeRoute(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Consent("consent", "Consent"),
    Nearby("nearby", "Nearby"),
    Share("share", "Share"),
    Settings("settings", "Settings");

    companion object {
        val tabs = listOf(Nearby, Share, Settings)
    }
}

@Composable
fun NodeRoot(container: NodeContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val answers by container.consent.answers.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val decided = NodeRules.isDecided(answers)
    val backStack by navController.currentBackStackEntryAsState()
    // Null until the NavHost has its first destination (cold start, rotation). The page view waits
    // for it, so a signed-in person does not send a spurious "signin" page view on every start.
    val route = backStack?.destination?.route
    val current = route ?: NodeRoute.SignIn.path

    // Page views only, per Infinitum analytics rules. Route names only.
    LaunchedEffect(route) {
        route?.let { container.analytics.pageView(it) }
    }

    val target = when {
        !signedIn -> NodeRoute.SignIn.path
        !decided -> NodeRoute.Consent.path
        else -> NodeRoute.Nearby.path
    }
    // Runs only when the gate changes (sign-in or consent), so normal tab taps are not overridden.
    LaunchedEffect(target) {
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
            if (signedIn && decided) NodeBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        NodeNavHost(
            navController = navController,
            container = container,
            startPath = target,
            padding = padding,
        )
    }
}

@Composable
private fun NodeNavHost(
    navController: NavHostController,
    container: NodeContainer,
    startPath: String,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = startPath,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        composable(NodeRoute.SignIn.path) {
            SignInScreen(
                auth = container.auth,
                productName = "Node",
                onSignedIn = {},
            )
        }
        composable(NodeRoute.Consent.path) {
            NodeConsentScreen(controller = container.consent)
        }
        composable(NodeRoute.Nearby.path) {
            NearbyScreen(repository = container.network, controller = container.consent)
        }
        composable(NodeRoute.Share.path) {
            ShareScreen(
                repository = container.network,
                controller = container.consent,
                onOpenSettings = { navController.navigate(NodeRoute.Settings.path) },
            )
        }
        composable(NodeRoute.Settings.path) {
            NodeSettingsScreen(container = container)
        }
    }
}

@Composable
private fun NodeBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        NodeRoute.tabs.forEach { route ->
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
