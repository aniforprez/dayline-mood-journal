package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dayline.app.DeviceClock
import com.dayline.app.R
import com.dayline.app.ui.day.DayRoute
import com.dayline.app.ui.day.parseDateArgument
import com.dayline.app.ui.editor.EditorRoute
import com.dayline.app.ui.home.HomeRoute
import java.time.Clock
import java.time.LocalDate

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

/** The bottom bar and its + button are only shown on the four tab routes. */
internal fun showsBottomBar(route: String?): Boolean = route in tabRoutes

/**
 * The app's navigation. [home], [day] and [editor] are the content of those destinations; they are parameters
 * so tests can run the shell without the database. [clock] decides which date the + button opens the editor
 * for, and which dates the Day and editor routes accept (never a future one).
 *
 * Only one destination is composed at a time, so a slot used in two destinations (the editor) never has two
 * live states to preserve.
 */
@Suppress("ContentSlotReused")
@Composable
fun NavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    clock: Clock = DeviceClock,
    home: @Composable (onOpenDay: (LocalDate) -> Unit, onOpenEntry: (Long) -> Unit) -> Unit = { openDay, openEntry ->
        HomeRoute(onOpenDay = openDay, onOpenEntry = openEntry)
    },
    day: @Composable (
        date: LocalDate,
        onBack: () -> Unit,
        onOpenEntry: (Long) -> Unit,
        onNewEntry: (LocalDate) -> Unit,
    ) -> Unit = { date, onBack, onOpenEntry, onNewEntry ->
        DayRoute(date, onBack, onOpenEntry, onNewEntry)
    },
    editor: @Composable (entryId: Long?, date: LocalDate, onClose: () -> Unit) -> Unit = { entryId, date, onClose ->
        EditorRoute(entryId, date, onClose)
    },
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBar = showsBottomBar(currentDestination?.route)
    val openDay: (LocalDate) -> Unit = { navController.navigate(Routes.day(it)) }
    val openEntry: (Long) -> Unit = { navController.navigate(Routes.editorEntry(it)) }
    val newEntryOn: (LocalDate) -> Unit = { navController.navigate(Routes.editor(it)) }
    val back: () -> Unit = { navController.popBackStack() }

    Box(modifier) {
        Scaffold(
            bottomBar = {
                if (showBar) {
                    NotchedBottomBar(
                        startTabs = {
                            topLevelDestinations.take(2).forEach { Tab(it, currentDestination, navController) }
                        },
                        endTabs = {
                            topLevelDestinations.drop(2).forEach { Tab(it, currentDestination, navController) }
                        },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                // consumeWindowInsets: the padding above already covers the system bars, so the Day and editor
                // screens (which handle the keyboard with imePadding) must not add it a second time.
                modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            ) {
                composable(Routes.HOME) { home(openDay, openEntry) }
                composable(Routes.CALENDAR) { EmptyScreen() }
                composable(Routes.MOOD) { EmptyScreen() }
                composable(Routes.SETTINGS) { EmptyScreen() }
                composable(Routes.DAY_PATTERN, arguments = dateArguments) { entry ->
                    // A malformed or future date falls back to today instead of crashing.
                    val date = parseDateArgument(entry.arguments?.getString(Routes.ARG_DATE), LocalDate.now(clock))
                    day(date, back, openEntry, newEntryOn)
                }
                composable(Routes.EDITOR_PATTERN, arguments = dateArguments) { entry ->
                    val date = parseDateArgument(entry.arguments?.getString(Routes.ARG_DATE), LocalDate.now(clock))
                    editor(null, date, back)
                }
                composable(Routes.EDITOR_ENTRY_PATTERN, arguments = entryArguments) { entry ->
                    val id = entry.arguments?.getLong(Routes.ARG_ENTRY_ID) ?: 0L
                    editor(id, LocalDate.now(clock), back)
                }
                // Placeholders; later tasks replace these.
                composable(Routes.SEARCH) { EmptyScreen() }
                composable(Routes.LOCK) { EmptyScreen() }
                composable(Routes.IMPORT) { EmptyScreen() }
                composable(Routes.EXPORT) { EmptyScreen() }
                composable(Routes.ONBOARDING) { EmptyScreen() }
            }
        }
        if (showBar) {
            // Drawn over the whole screen, not inside the bar, so the part of the button above the bar stays tappable.
            NewEntryButton(
                onClick = { navController.navigate(Routes.editor(LocalDate.now(clock))) },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                        .padding(bottom = BottomBarMetrics.BUTTON_BOTTOM_OFFSET),
            )
        }
    }
}

private val dateArguments = listOf(navArgument(Routes.ARG_DATE) { type = NavType.StringType })
private val entryArguments = listOf(navArgument(Routes.ARG_ENTRY_ID) { type = NavType.LongType })

@Composable
private fun RowScope.Tab(
    destination: TopLevelDestination,
    currentDestination: NavDestination?,
    navController: NavHostController,
) {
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

@Composable
private fun EmptyScreen() {
    Box(Modifier.fillMaxSize())
}
