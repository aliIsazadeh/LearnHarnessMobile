package com.esum.learnfarmore

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.ui.components.LearnHarnessLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.esum.learnfarmore.data.ThemeMode
import com.esum.learnfarmore.ui.graph.GraphScreen
import com.esum.learnfarmore.ui.home.HomeScreen
import com.esum.learnfarmore.ui.onboarding.OnboardingScreen
import com.esum.learnfarmore.ui.onboarding.shouldShowOnboarding
import com.esum.learnfarmore.ui.session.SessionScreen
import com.esum.learnfarmore.ui.settings.SettingsScreen
import com.esum.learnfarmore.ui.theme.LearnHarnessTheme
import com.esum.learnfarmore.ui.trail.TrailScreen
import kotlinx.serialization.Serializable

@Serializable
internal object HomeRoute

@Serializable
internal data class SessionRoute(val id: String)

@Serializable
internal data class TrailRoute(val id: String)

@Serializable
internal object GraphRoute

@Serializable
internal object SettingsRoute

@Composable
fun App(container: AppContainer) {
    val settings by container.settings.settings.collectAsState()
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    LearnHarnessTheme(
        darkTheme = darkTheme,
        fontScale = settings.fontSize.scale,
        themeStyle = settings.themeStyle,
        normalAccentColor = settings.normalAccentColor,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            var ready by remember { mutableStateOf(false) }
            var onboarding by remember { mutableStateOf(false) }
            var openSettings by remember { mutableStateOf(false) }
            LaunchedEffect(container) {
                container.load()
                val settings = container.settings.settings.value
                onboarding = shouldShowOnboarding(
                    requiresApiKey = settings.requiresApiKey(),
                    hasStoredKey = !container.settings.activeApiKey().isNullOrBlank(),
                    sessionCount = container.sessions.sessions.value.size,
                )
                ready = true
            }
            if (ready && onboarding) {
                OnboardingScreen { toSettings ->
                    openSettings = toSettings
                    onboarding = false
                }
            } else if (ready) {
                AppNavigation(container, openSettings)
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LearnHarnessLoadingIndicator(size = 50.dp)
                }
            }
        }
    }
}

@Composable
private fun AppNavigation(container: AppContainer, startInSettings: Boolean) {
    val navController = rememberNavController()
    val back: () -> Unit = { navController.popBackStack() }
    LaunchedEffect(startInSettings) {
        if (startInSettings) navController.navigate(SettingsRoute)
    }
    NavHost(navController = navController, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                container = container,
                onOpenSession = { navController.navigate(SessionRoute(it)) },
                onOpenGraph = { navController.navigate(GraphRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
            )
        }
        composable<SessionRoute> { entry ->
            SessionScreen(
                sessionId = entry.toRoute<SessionRoute>().id,
                container = container,
                onBack = back,
                onOpenSettings = { navController.navigate(SettingsRoute) },
                onOpenTrail = { navController.navigate(TrailRoute(it)) },
                onOpenGraph = { navController.navigate(GraphRoute) },
                onOpenSession = { navController.navigate(SessionRoute(it)) },
            )
        }
        composable<TrailRoute> { entry ->
            TrailScreen(sessionId = entry.toRoute<TrailRoute>().id, container = container, onBack = back)
        }
        composable<GraphRoute> {
            GraphScreen(
                container = container,
                onBack = back,
                onOpenSession = { navController.navigate(SessionRoute(it)) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(container = container, onBack = back)
        }
    }
}
