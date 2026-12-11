package com.antidoom.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.antidoom.app.R
import com.antidoom.app.ui.adaptivity.AdaptivityScreen
import com.antidoom.app.ui.apps.AppsScreen
import com.antidoom.app.ui.interrupt.InterruptionScreen
import com.antidoom.app.ui.metrics.MetricsScreen
import com.antidoom.app.ui.settings.SettingsScreen

object Routes {
    const val APPS = "apps"
    const val SETTINGS = "settings"
    const val ADAPTIVITY = "adaptivity"
    const val METRICS = "metrics"
    const val INTERRUPT = "interrupt/{source}"
    fun interrupt(source: String) = "interrupt/$source"
}

private data class BottomItem(val route: String, val label: String, @DrawableRes val icon: Int)

private val bottomItems = listOf(
    BottomItem(Routes.APPS, "Додатки", R.drawable.ic_nav_apps),
    BottomItem(Routes.SETTINGS, "Параметри", R.drawable.ic_nav_settings),
    BottomItem(Routes.ADAPTIVITY, "Адаптивність", R.drawable.ic_nav_adaptive),
    BottomItem(Routes.METRICS, "Показники", R.drawable.ic_nav_metrics),
)

@Composable
fun AppRoot(mainViewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val inInterruption = route == Routes.INTERRUPT
    val pending by mainViewModel.pendingTrigger.collectAsStateWithLifecycle()

    LaunchedEffect(inInterruption) { mainViewModel.setInterruptionActive(inInterruption) }

    // Етап 1 → Етап 2: подія тригера відкриває повноекранне переривання.
    LaunchedEffect(pending, route) {
        val source = pending ?: return@LaunchedEffect
        if (route == null) return@LaunchedEffect
        if (!inInterruption) {
            navController.navigate(Routes.interrupt(source.name)) { launchSingleTop = true }
        }
        mainViewModel.consumeTrigger()
    }

    Scaffold(
        bottomBar = {
            if (!inInterruption) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    bottomItems.forEach { item ->
                        NavigationBarItem(
                            selected = route == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(painterResource(item.icon), contentDescription = item.label) },
                            label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.APPS,
            modifier = Modifier.fillMaxSize().padding(padding),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            val navigateToApps = {
                navController.navigate(Routes.APPS) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
            composable(Routes.APPS) {
                AppsScreen()
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onTestTrigger = mainViewModel::testTriggerNow,
                    onOpenApps = navigateToApps,
                )
            }
            composable(Routes.ADAPTIVITY) {
                AdaptivityScreen()
            }
            composable(Routes.METRICS) {
                MetricsScreen()
            }
            composable(
                route = Routes.INTERRUPT,
                arguments = listOf(navArgument("source") { type = NavType.StringType }),
                enterTransition = { slideInVertically { it / 3 } + fadeIn() },
                exitTransition = { slideOutVertically { it / 3 } + fadeOut() },
            ) {
                InterruptionScreen(onFinished = { navController.popBackStack() })
            }
        }
    }
}

