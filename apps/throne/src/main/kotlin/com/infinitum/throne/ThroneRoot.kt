package com.infinitum.throne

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

/** Destinations. Sign-in is the only gate: this test build collects no personal data. */
enum class ThroneRoute(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Home("home", "Home"),
    Settings("settings", "Settings"),
    About("about", "About");

    companion object {
        val tabs = listOf(Home, Settings, About)
    }
}

@Composable
fun ThroneRoot(container: ThroneContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val backStack by navController.currentBackStackEntryAsState()
    // Null until the NavHost has its first destination (cold start, rotation). The page view waits
    // for it, so a signed-in person does not send a spurious "signin" page view on every start.
    val route = backStack?.destination?.route
    val current = route ?: ThroneRoute.SignIn.path

    // Page views only, per Infinitum analytics rules. Route names only.
    LaunchedEffect(route) {
        route?.let { container.analytics.pageView(it) }
    }

    val target = if (signedIn) ThroneRoute.Home.path else ThroneRoute.SignIn.path
    // Runs only when sign-in changes, so normal tab taps are not overridden.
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
            if (signedIn) ThroneBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        ThroneNavHost(
            navController = navController,
            container = container,
            startPath = target,
            padding = padding,
        )
    }
}

@Composable
private fun ThroneNavHost(
    navController: NavHostController,
    container: ThroneContainer,
    startPath: String,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = startPath,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        composable(ThroneRoute.SignIn.path) {
            SignInScreen(
                auth = container.auth,
                productName = "THRONE][OS",
                onSignedIn = {},
            )
        }
        composable(ThroneRoute.Home.path) {
            ThroneHomeScreen(settingsStore = container.settings)
        }
        composable(ThroneRoute.Settings.path) {
            ThroneSettingsScreen(container = container)
        }
        composable(ThroneRoute.About.path) {
            ThroneAboutScreen(settingsStore = container.settings)
        }
    }
}

@Composable
private fun ThroneBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        ThroneRoute.tabs.forEach { route ->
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
