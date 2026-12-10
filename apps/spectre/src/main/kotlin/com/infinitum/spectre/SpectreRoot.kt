package com.infinitum.spectre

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
enum class SpectreRoute(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Pipeline("pipeline", "Pipeline"),
    Contacts("contacts", "Contacts"),
    Settings("settings", "Settings");

    companion object {
        val tabs = listOf(Pipeline, Contacts, Settings)
    }
}

@Composable
fun SpectreRoot(container: SpectreContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val backStack by navController.currentBackStackEntryAsState()
    // Null until the NavHost has its first destination (cold start, rotation). The page view waits
    // for it, so a signed-in person does not send a spurious "signin" page view on every start.
    val route = backStack?.destination?.route
    val current = route ?: SpectreRoute.SignIn.path

    // Page views only, per Infinitum analytics rules.
    LaunchedEffect(route) {
        route?.let { container.analytics.pageView(it) }
    }

    LaunchedEffect(signedIn) {
        val target = if (signedIn) SpectreRoute.Pipeline.path else SpectreRoute.SignIn.path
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
            if (signedIn) SpectreBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        SpectreNavHost(
            navController = navController,
            container = container,
            startPath = if (signedIn) SpectreRoute.Pipeline.path else SpectreRoute.SignIn.path,
            padding = padding,
        )
    }
}

@Composable
private fun SpectreNavHost(
    navController: NavHostController,
    container: SpectreContainer,
    startPath: String,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = startPath,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        composable(SpectreRoute.SignIn.path) {
            SignInScreen(
                auth = container.auth,
                productName = "Spectre",
                onSignedIn = {},
            )
        }
        composable(SpectreRoute.Pipeline.path) {
            PipelineScreen(repository = container.crm)
        }
        composable(SpectreRoute.Contacts.path) {
            ContactsScreen(repository = container.crm)
        }
        composable(SpectreRoute.Settings.path) {
            SpectreSettingsScreen(container = container)
        }
    }
}

@Composable
private fun SpectreBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        SpectreRoute.tabs.forEach { route ->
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
