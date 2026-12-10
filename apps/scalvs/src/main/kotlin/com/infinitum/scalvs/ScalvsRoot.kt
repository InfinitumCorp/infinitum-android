package com.infinitum.scalvs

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

/** Top-level destinations. The sign-in route is only reachable while signed out. */
enum class Route(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Agents("agents", "Agents"),
    Approvals("approvals", "Approvals"),
    Activity("activity", "Activity"),
    Assistant("assistant", "Assistant"),
    Settings("settings", "Settings");

    companion object {
        val tabs = listOf(Agents, Approvals, Activity, Assistant, Settings)
    }
}

@Composable
fun ScalvsRoot(container: ScalvsContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val backStack by navController.currentBackStackEntryAsState()
    // Null until the NavHost has its first destination (cold start, rotation). The page view waits
    // for it, so a signed-in person does not send a spurious "signin" page view on every start.
    val route = backStack?.destination?.route
    val current = route ?: Route.SignIn.path

    // Page views only, per Infinitum analytics rules.
    LaunchedEffect(route) {
        route?.let { container.analytics.pageView(it) }
    }

    // Move between the sign-in gate and the app shell whenever the session changes.
    LaunchedEffect(signedIn) {
        val target = if (signedIn) Route.Agents.path else Route.SignIn.path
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
            if (signedIn) ScalvsBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        ScalvsNavHost(
            navController = navController,
            container = container,
            startPath = if (signedIn) Route.Agents.path else Route.SignIn.path,
            padding = padding,
        )
    }
}

@Composable
private fun ScalvsNavHost(
    navController: NavHostController,
    container: ScalvsContainer,
    startPath: String,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = startPath,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        composable(Route.SignIn.path) {
            SignInScreen(
                auth = container.auth,
                productName = "SCALVS",
                onSignedIn = {},
            )
        }
        composable(Route.Agents.path) {
            AgentsScreen(fleet = container.fleet)
        }
        composable(Route.Approvals.path) {
            ApprovalsScreen(fleet = container.fleet)
        }
        composable(Route.Activity.path) {
            ActivityScreen(fleet = container.fleet)
        }
        composable(Route.Assistant.path) {
            ConsoleScreen(assistant = container.assistant)
        }
        composable(Route.Settings.path) {
            ScalvsSettingsScreen(container = container)
        }
    }
}

@Composable
private fun ScalvsBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        Route.tabs.forEach { route ->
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
