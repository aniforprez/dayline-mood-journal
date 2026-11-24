package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dayline.app.R

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

private val topLevelDestinations =
    listOf(
        TopLevelDestination(Routes.HOME, R.string.nav_today, Icons.Filled.Home),
        TopLevelDestination(Routes.CALENDAR, R.string.nav_calendar, Icons.Filled.DateRange),
        TopLevelDestination(Routes.MOOD, R.string.nav_mood, Icons.Filled.Favorite),
        TopLevelDestination(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings),
    )

private val tabRoutes = topLevelDestinations.map { it.route }.toSet()

/** The bottom bar is only shown on the four tab routes. */
internal fun showsBottomBar(route: String?): Boolean = route in tabRoutes

@Composable
fun NavGraph(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        modifier = modifier,
        bottomBar = {
            if (showsBottomBar(currentDestination?.route)) {
                NavigationBar {
                    topLevelDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(stringResource(destination.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.HOME) { EmptyScreen() }
            composable(Routes.CALENDAR) { EmptyScreen() }
            composable(Routes.MOOD) { EmptyScreen() }
            composable(Routes.SETTINGS) { EmptyScreen() }
            // Placeholders; later tasks replace these (and refine the parameterised routes).
            composable(Routes.DAY) { EmptyScreen() }
            composable(Routes.EDITOR) { EmptyScreen() }
            composable(Routes.SEARCH) { EmptyScreen() }
            composable(Routes.LOCK) { EmptyScreen() }
            composable(Routes.IMPORT) { EmptyScreen() }
            composable(Routes.EXPORT) { EmptyScreen() }
            composable(Routes.ONBOARDING) { EmptyScreen() }
        }
    }
}

@Composable
private fun EmptyScreen() {
    Box(Modifier.fillMaxSize())
}
