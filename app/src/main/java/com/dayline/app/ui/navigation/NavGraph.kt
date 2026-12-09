package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dayline.app.DeviceClock
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.ui.calendar.CalendarRoute
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.common.rememberWindowSpan
import com.dayline.app.ui.day.DayRoute
import com.dayline.app.ui.day.parseDateArgument
import com.dayline.app.ui.editor.EditorDrawerState
import com.dayline.app.ui.editor.EditorRoute
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.editor.rememberEditorDrawerState
import com.dayline.app.ui.home.FaceFlightHost
import com.dayline.app.ui.home.HomeRoute
import com.dayline.app.ui.mood.MoodRoute
import com.dayline.app.ui.onboarding.OnboardingRoute
import com.dayline.app.ui.search.SearchRoute
import com.dayline.app.ui.settings.SettingsRoute
import kotlinx.coroutines.flow.first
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
 * for (unless Home or Calendar, while shown, has another day selected), and which dates the Day route accepts
 * (never a future one). Home shows the days of its week in place; it opens no Day screen.
 *
 * The editor is not a destination: it is a drawer over whichever screen opened it (the + button, an entry's tap),
 * held by one [EditorDrawerState][com.dayline.app.ui.editor.EditorDrawerState] saved with the screen and hosted by
 * [EditorDrawerHost]. The [editor] slot is the drawer's content and answers the session's close requests; [sessions]
 * holds its view models.
 *
 * A link into the app ([deepLink]: a tap on the reminder, the shortcut, the tile) is carried out once the graph is
 * up, whether the app was just started or is running, and then [onConsumeDeepLink] is called. The editor opens as a
 * drawer over whatever is shown (over Home on a cold start), a Day link goes to that day and a Home link to the
 * Home tab. With [startOnboarding] the graph starts on the first-run [onboarding] screen, which calls its `onDone`
 * to go to Home.
 */
@Suppress(
    "CyclomaticComplexMethod", // The graph's wiring: one branch per slot default and per destination.
    "ContentSlotReused", // The editor slot is called once, in the drawer; the lint sees it next to other slots.
)
@Composable
fun NavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    clock: Clock = DeviceClock,
    deepLink: DeepLinkRequest? = null,
    onConsumeDeepLink: () -> Unit = {},
    startOnboarding: Boolean = false,
    sessions: EditorSessions = viewModel(),
    home: @Composable (
        onSelectedChange: (LocalDate?) -> Unit,
        onOpenEntry: (Long) -> Unit,
        onOpenSearch: () -> Unit,
    ) -> Unit = { selectedChange, openEntry, openSearch ->
        HomeRoute(onSelectedChange = selectedChange, onOpenEntry = openEntry, onOpenSearch = openSearch)
    },
    search: @Composable (onBack: () -> Unit, onOpenDay: (LocalDate) -> Unit) -> Unit = { onBack, openDay ->
        SearchRoute(onBack, openDay)
    },
    calendar: @Composable (
        onOpenDay: (LocalDate) -> Unit,
        onOpenEntry: (Long) -> Unit,
        onNewEntry: (LocalDate) -> Unit,
        onSelectedChange: (LocalDate?) -> Unit,
    ) -> Unit = { openDay, openEntry, newEntry, selectedChange ->
        CalendarRoute(openDay, openEntry, newEntry, selectedChange)
    },
    mood: @Composable (onOpenDay: (LocalDate) -> Unit) -> Unit = { openDay -> MoodRoute(openDay) },
    settings: @Composable () -> Unit = { SettingsRoute() },
    day: @Composable (
        date: LocalDate,
        onBack: () -> Unit,
        onOpenEntry: (Long) -> Unit,
        onNewEntry: (LocalDate) -> Unit,
    ) -> Unit = { date, onBack, onOpenEntry, onNewEntry ->
        DayRoute(date, onBack, onOpenEntry, onNewEntry)
    },
    editor: @Composable (session: EditorSession) -> Unit = { EditorRoute(it) },
    onboarding: @Composable (onDone: () -> Unit) -> Unit = { OnboardingRoute(it) },
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // Tabs show their navigation as the notched bottom bar, or as a rail in the wide layout; it is the same
    // navigation on the same destinations.
    val appLayout = rememberAppLayout()
    val showNavigation = showsBottomBar(currentDestination?.route)
    val showBar = showNavigation && !appLayout.wide
    val showRail = showNavigation && appLayout.wide

    // The day selected on the Calendar tab, and the past day shown on Home (null on today), which the + button opens
    // the editor for while that tab is shown.
    var calendarSelected by remember { mutableStateOf<LocalDate?>(null) }
    var homeSelected by remember { mutableStateOf<LocalDate?>(null) }
    val drawer = rememberEditorDrawerState()
    // A link into the app, at start or while running.
    val consumeLink by rememberUpdatedState(onConsumeDeepLink)
    LaunchedEffect(deepLink) {
        if (deepLink != null) {
            // The graph is set while the Scaffold's content is composed, a pass after this effect first runs.
            navController.currentBackStackEntryFlow.first()
            // Text carried in waits for the open editor to close: it must never be dropped.
            if (deepLink is DeepLinkRequest.NewEntry && deepLink.text.isNotEmpty()) {
                snapshotFlow { drawer.open }.first { it == null }
            }
            navController.follow(deepLink, drawer, LocalDate.now(clock))
            consumeLink()
        }
    }

    // A screen acts only while its own back stack entry is RESUMED. A second tap during the transition, or a
    // close that follows a save, then finds its entry already leaving and does nothing, instead of popping or
    // pushing a second time.
    fun open(
        from: NavBackStackEntry,
        route: String,
    ) {
        if (from.isResumed()) navController.navigate(route)
    }

    fun close(from: NavBackStackEntry) {
        if (from.isResumed()) navController.popBackStack()
    }

    // The editor opens once however often it is asked: a second tap on the way in must not start a second session.
    fun openEntry(
        from: NavBackStackEntry,
        id: Long,
    ) {
        if (from.isResumed() && drawer.open == null) drawer.openEntry(id)
    }

    fun openNew(
        from: NavBackStackEntry,
        date: LocalDate,
    ) {
        if (from.isResumed() && drawer.open == null) drawer.openNew(date)
    }

    // The + button of the bar and of the rail: the editor for the day the tab has selected, else today.
    fun newEntry() {
        navController.currentBackStackEntry?.let {
            val date =
                when (it.destination.route) {
                    Routes.CALENDAR -> calendarSelected
                    Routes.HOME -> homeSelected
                    else -> null
                }
            openNew(it, date ?: LocalDate.now(clock))
        }
    }

    CompositionLocalProvider(LocalAppLayout provides appLayout) {
        FaceFlightHost(modifier) {
            EditorDrawerHost(
                drawer = drawer,
                editor = editor,
                sessions = sessions,
            ) {
                Scaffold(
                    // The system bars and the display cutout, whichever edge it is on (the phone turned either way).
                    contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
                    bottomBar = {
                        if (showBar) {
                            NotchedBottomBar(
                                modifier = Modifier.testTag("bottomBar"),
                                labels = topLevelDestinations.map { stringResource(it.labelRes) },
                                startTabs = { showAllLabels ->
                                    topLevelDestinations.take(2).forEach {
                                        Tab(it, currentDestination, navController, showAllLabels)
                                    }
                                },
                                endTabs = { showAllLabels ->
                                    topLevelDestinations.drop(2).forEach {
                                        Tab(it, currentDestination, navController, showAllLabels)
                                    }
                                },
                            )
                        }
                    },
                ) { innerPadding ->
                    val layoutDirection = LocalLayoutDirection.current
                    val animationsEnabled = rememberAnimationsEnabled()
                    // On a tab the content draws under the bar, so the notch around the + button shows it and not the
                    // plain page: the host takes everything but the bottom padding, which each tab screen gets through
                    // LocalBottomBarPadding and adds to its own bottom content padding. Elsewhere the content stops
                    // above the bar (or there is none), as before. Beside the rail (no bar) nothing is reserved at the
                    // bottom, and the host starts where the rail ends.
                    val hostPadding = hostPadding(showBar, showRail, innerPadding, layoutDirection)
                    val barPadding = if (showBar) innerPadding.calculateBottomPadding() else 0.dp
                    // The same Row in both layouts, with the host after the rail's `if`, so the host keeps its place in
                    // the composition (and its back stack, saved state and animations) when the layout changes.
                    // In a tabletop posture (a horizontal fold) everything stays in the half above the fold; the layout
                    // already counts only that height (see appLayoutFor).
                    val span = rememberWindowSpan()
                    val belowFold = span.belowFold(appLayout.tabletopFold?.top)
                    Row(
                        Modifier
                            .fillMaxSize()
                            .then(span.modifier)
                            .padding(bottom = with(LocalDensity.current) { belowFold.toDp() }),
                    ) {
                        if (showRail) {
                            AppNavigationRail(onNewEntry = ::newEntry) {
                                topLevelDestinations.forEach { RailTabFor(it, currentDestination, navController) }
                            }
                        }
                        CompositionLocalProvider(LocalBottomBarPadding provides barPadding) {
                            NavHost(
                                navController = navController,
                                startDestination = if (startOnboarding) Routes.ONBOARDING else Routes.HOME,
                                // consumeWindowInsets: the padding above already covers the system bars, so the Day
                                // screen (which handles the keyboard with imePadding) must not add it again.
                                enterTransition = { pageEnter(pop = false, animate = animationsEnabled()) },
                                exitTransition = { pageExit(pop = false, animate = animationsEnabled()) },
                                popEnterTransition = { pageEnter(pop = true, animate = animationsEnabled()) },
                                popExitTransition = { pageExit(pop = true, animate = animationsEnabled()) },
                                // A Back swipe moves like a Back press; the defaults would scale.
                                predictivePopEnterTransition = { pageEnter(pop = true, animate = animationsEnabled()) },
                                predictivePopExitTransition = { pageExit(pop = true, animate = animationsEnabled()) },
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .padding(hostPadding)
                                        .consumeWindowInsets(innerPadding),
                            ) {
                                composable(Routes.HOME) { entry ->
                                    home(
                                        { homeSelected = it },
                                        { openEntry(entry, it) },
                                        { open(entry, Routes.SEARCH) },
                                    )
                                }
                                composable(Routes.CALENDAR) { entry ->
                                    calendar(
                                        { open(entry, Routes.day(it)) },
                                        { openEntry(entry, it) },
                                        { openNew(entry, it) },
                                        { calendarSelected = it },
                                    )
                                }
                                composable(Routes.MOOD) { entry -> mood { open(entry, Routes.day(it)) } }
                                composable(Routes.SETTINGS) { settings() }
                                composable(Routes.DAY_PATTERN, arguments = dateArguments) { entry ->
                                    // A malformed or future date falls back to today instead of crashing.
                                    val date =
                                        parseDateArgument(
                                            entry.arguments?.getString(Routes.ARG_DATE),
                                            LocalDate.now(clock),
                                        )
                                    day(date, { close(entry) }, { openEntry(entry, it) }, { openNew(entry, it) })
                                }
                                composable(Routes.SEARCH) { entry ->
                                    search({ close(entry) }, { open(entry, Routes.day(it)) })
                                }
                                // A placeholder; a later task replaces it.
                                composable(Routes.LOCK) { EmptyScreen() }
                                composable(Routes.ONBOARDING) { onboarding { navController.leaveOnboarding() } }
                            }
                        }
                    }
                }
                if (showBar) {
                    // Drawn over the whole screen, not inside the bar, so the part of the button above the bar stays
                    // tappable.
                    NewEntryButton(
                        onClick = ::newEntry,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                                .padding(bottom = BottomBarMetrics.BUTTON_BOTTOM_OFFSET),
                    )
                }
            }
        }
    }
}

private fun NavBackStackEntry.isResumed(): Boolean = lifecycle.currentState == Lifecycle.State.RESUMED

private val dateArguments = listOf(navArgument(Routes.ARG_DATE) { type = NavType.StringType })

@Composable
private fun RowScope.Tab(
    destination: TopLevelDestination,
    currentDestination: NavDestination?,
    navController: NavHostController,
    showAllLabels: Boolean,
) {
    BarTab(
        label = stringResource(destination.labelRes),
        icon = destination.icon,
        selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true,
        showAllLabels = showAllLabels,
        onClick = { navController.openTab(destination.route) },
    )
}

@Composable
private fun RailTabFor(
    destination: TopLevelDestination,
    currentDestination: NavDestination?,
    navController: NavHostController,
) {
    RailTab(
        label = stringResource(destination.labelRes),
        icon = destination.icon,
        selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true,
        onClick = { navController.openTab(destination.route) },
    )
}

/**
 * Shows the tab [route], keeping each tab's own state. Home is under every other tab (the graph starts on it, or on
 * onboarding, which is left for it), so going to it is a plain pop, which the host animates like any Back, with
 * Today's own entry (a `launchSingleTop` navigate would pop down to it and then put a copy of its entry in its place).
 */
private fun NavHostController.openTab(route: String) {
    val home = checkNotNull(graph.findNode(Routes.HOME))
    if (route == Routes.HOME) {
        popBackStack(home.id, inclusive = false, saveState = true)
    } else {
        navigate(route) {
            popUpTo(home.id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

/** Leaves the first-run screen for Home, which it replaces, so Back leaves the app. */
private fun NavHostController.leaveOnboarding() {
    navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
}

/**
 * Carries out [link]. The editor opens once however often it is asked, over whatever is shown. A link that arrives on
 * the first-run screen skips it (and does not mark it done), as one at start does.
 */
private fun NavHostController.follow(
    link: DeepLinkRequest,
    drawer: EditorDrawerState,
    today: LocalDate,
) {
    if (currentDestination?.route == Routes.ONBOARDING) leaveOnboarding()
    when (link) {
        is DeepLinkRequest.NewEntry -> if (drawer.open == null) drawer.openNew(today, link.text)
        is DeepLinkRequest.Entry -> if (drawer.open == null) drawer.openEntry(link.id)
        is DeepLinkRequest.Day -> {
            val showing =
                currentBackStackEntry
                    ?.takeIf { it.destination.route == Routes.DAY_PATTERN }
                    ?.arguments
                    ?.getString(Routes.ARG_DATE)
            if (showing != link.date.toString()) navigate(Routes.day(link.date))
        }
        DeepLinkRequest.Home -> openTab(Routes.HOME)
    }
}

@Composable
private fun EmptyScreen() {
    Box(Modifier.fillMaxSize())
}
