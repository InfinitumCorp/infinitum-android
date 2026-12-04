package com.infinitum.veil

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
enum class VeilRoute(val path: String, val label: String) {
    SignIn("signin", "Sign in"),
    Browse("browse", "Browse"),
    Privacy("privacy", "Privacy"),
    Settings("settings", "Settings");

    companion object {
        val tabs = listOf(Browse, Privacy, Settings)
    }
}

@Composable
fun VeilRoot(container: VeilContainer) {
    val navController = rememberNavController()
    val authState by container.auth.state.collectAsState()
    val signedIn = authState is AuthState.SignedIn
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route ?: VeilRoute.SignIn.path

    // Move between the sign-in gate and the browser whenever the session changes.
    LaunchedEffect(signedIn) {
        val target = if (signedIn) VeilRoute.Browse.path else VeilRoute.SignIn.path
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
            if (signedIn) VeilBottomBar(navController = navController, current = current)
        },
    ) { padding ->
        VeilNavHost(
            navController = navController,
            container = container,
            startPath = if (signedIn) VeilRoute.Browse.path else VeilRoute.SignIn.path,
            padding = padding,
        )
    }
}

@Composable
private fun VeilNavHost(
    navController: NavHostController,
    container: VeilContainer,
    startPath: String,
    padding: PaddingValues,
) {
    NavHost(
        navController = navController,
        startDestination = startPath,
        modifier = Modifier.fillMaxSize().padding(padding),
    ) {
        composable(VeilRoute.SignIn.path) {
            SignInScreen(
                auth = container.auth,
                productName = "Veil",
                onSignedIn = {},
            )
        }
        composable(VeilRoute.Browse.path) { BrowseScreen(history = container.history) }
        composable(VeilRoute.Privacy.path) { PrivacyScreen(history = container.history) }
        composable(VeilRoute.Settings.path) { VeilSettingsScreen(container = container) }
    }
}

@Composable
private fun VeilBottomBar(navController: NavHostController, current: String) {
    NavigationBar(containerColor = InfinitumColors.PaperRaised) {
        VeilRoute.tabs.forEach { route ->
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
