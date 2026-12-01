package com.dayline.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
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
import com.dayline.app.ui.calendar.CalendarRoute
import com.dayline.app.ui.common.LocalEntryMorph
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.boundsOnScreen
import com.dayline.app.ui.day.DayRoute
import com.dayline.app.ui.day.parseDateArgument
import com.dayline.app.ui.editor.EditorRoute
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.editor.rememberEditorDrawerState
import com.dayline.app.ui.home.FaceFlightHost
import com.dayline.app.ui.home.HomeRoute
import com.dayline.app.ui.mood.MoodRoute
import com.dayline.app.ui.search.SearchRoute
import com.dayline.app.ui.settings.SettingsRoute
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
 * for, and which dates the Day route accepts (never a future one).
 *
 * The editor is not a destination: it is a drawer over whichever screen opened it (the + button, an entry's tap),
 * held by one [EditorDrawerState][com.dayline.app.ui.editor.EditorDrawerState] saved with the screen and hosted by
 * [EditorDrawerHost], which also does the save morph ([onEntryMorph] is told which entry morphs, for tests). The
 * drawer opens for [initialEditor] when the app is started by a link to the editor, over Home. The [editor] slot is
 * the drawer's content and answers the session's close requests.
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
    initialEditor: EditorTarget? = null,
    editorRequest: EditorTarget? = null,
    onConsumeEditorRequest: () -> Unit = {},
    onEntryMorph: (entryId: Long) -> Unit = {},
    home: @Composable (
        onOpenDay: (LocalDate) -> Unit,
        onOpenEntry: (Long) -> Unit,
        onOpenSearch: () -> Unit,
    ) -> Unit = { openDay, openEntry, openSearch ->
        HomeRoute(onOpenDay = openDay, onOpenEntry = openEntry, onOpenSearch = openSearch)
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
    settings: @Composable (onOpenImport: () -> Unit, onOpenExport: () -> Unit) -> Unit = { openImport, openExport ->
        SettingsRoute(openImport, openExport)
    },
    day: @Composable (
        date: LocalDate,
        onBack: () -> Unit,
        onOpenEntry: (Long) -> Unit,
        onNewEntry: (LocalDate) -> Unit,
    ) -> Unit = { date, onBack, onOpenEntry, onNewEntry ->
        DayRoute(date, onBack, onOpenEntry, onNewEntry)
    },
    editor: @Composable (session: EditorSession) -> Unit = { EditorRoute(it) },
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBar = showsBottomBar(currentDestination?.route)

    // The day selected on the Calendar tab, which the + button opens the editor for while that tab is shown.
    var calendarSelected by remember { mutableStateOf<LocalDate?>(null) }
    val drawer = rememberEditorDrawerState(initialEditor)
    // A request that arrives while the app is running, such as a tap on the daily reminder.
    val consumeRequest by rememberUpdatedState(onConsumeEditorRequest)
    LaunchedEffect(editorRequest) {
        if (editorRequest is EditorTarget.New) {
            if (drawer.open == null) drawer.openNew(editorRequest.date)
            consumeRequest()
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

    FaceFlightHost(modifier) {
        EditorDrawerHost(
            drawer = drawer,
            navController = navController,
            clock = clock,
            calendarSelected = { calendarSelected },
            onEntryMorph = onEntryMorph,
            editor = editor,
        ) {
            val morph = LocalEntryMorph.current
            Scaffold(
                bottomBar = {
                    if (showBar) {
                        NotchedBottomBar(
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
                // On a tab the content draws under the bar, so the notch around the + button shows it and not the
                // plain page: the host takes everything but the bottom padding, which each tab screen gets through
                // LocalBottomBarPadding and adds to its own bottom content padding. Elsewhere the content stops
                // above the bar (or there is none), as before.
                val hostPadding = hostPadding(showBar, innerPadding, layoutDirection)
                val barPadding = if (showBar) innerPadding.calculateBottomPadding() else 0.dp
                val barPaddingPx = with(LocalDensity.current) { barPadding.toPx() }
                CompositionLocalProvider(LocalBottomBarPadding provides barPadding) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        // consumeWindowInsets: the padding above already covers the system bars, so the Day screen
                        // (which handles the keyboard with imePadding) must not add it again.
                        enterTransition = { pageEnter(pop = false) },
                        exitTransition = { pageExit(pop = false) },
                        popEnterTransition = { pageEnter(pop = true) },
                        popExitTransition = { pageExit(pop = true) },
                        modifier =
                            Modifier
                                .padding(hostPadding)
                                .consumeWindowInsets(innerPadding)
                                // What can be seen of a screen: not what the bar covers. A card must be in here to
                                // morph.
                                .onGloballyPositioned {
                                    val b = it.boundsOnScreen()
                                    morph?.visibleArea = Rect(b.left, b.top, b.right, b.bottom - barPaddingPx)
                                },
                    ) {
                        composable(Routes.HOME) { entry ->
                            home(
                                { open(entry, Routes.day(it)) },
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
                        composable(Routes.SETTINGS) { entry ->
                            settings({ open(entry, Routes.IMPORT) }, { open(entry, Routes.EXPORT) })
                        }
                        composable(Routes.DAY_PATTERN, arguments = dateArguments) { entry ->
                            // A malformed or future date falls back to today instead of crashing.
                            val date =
                                parseDateArgument(entry.arguments?.getString(Routes.ARG_DATE), LocalDate.now(clock))
                            day(date, { close(entry) }, { openEntry(entry, it) }, { openNew(entry, it) })
                        }
                        composable(Routes.SEARCH) { entry ->
                            search({ close(entry) }, { open(entry, Routes.day(it)) })
                        }
                        // Placeholders; later tasks replace these.
                        composable(Routes.LOCK) { EmptyScreen() }
                        composable(Routes.IMPORT) { EmptyScreen() }
                        composable(Routes.EXPORT) { EmptyScreen() }
                        composable(Routes.ONBOARDING) { EmptyScreen() }
                    }
                }
            }
            if (showBar) {
                // Drawn over the whole screen, not inside the bar, so the part of the button above the bar stays
                // tappable.
                NewEntryButton(
                    onClick = {
                        navController.currentBackStackEntry?.let {
                            val date = if (it.destination.route == Routes.CALENDAR) calendarSelected else null
                            openNew(it, date ?: LocalDate.now(clock))
                        }
                    },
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

/** The place of [route] in the bottom bar, left to right, or null for a screen that is not a tab. */
internal fun tabIndex(route: String?): Int? = topLevelDestinations.indexOfFirst { it.route == route }.takeIf { it >= 0 }

/** Which way a page moves: new pages come in from the right (forward) or the left (backward). */
internal enum class PageSlide { FORWARD, BACKWARD }

/**
 * The way the page moves when the screen changes from [initial] to [target]. Between tabs it follows their order in
 * the bar: a tab to the right comes in from the right, one to the left from the left. Otherwise going deeper (Day,
 * Search) is forward and going back ([pop]) is backward.
 */
internal fun pageSlide(
    initial: String?,
    target: String?,
    pop: Boolean,
): PageSlide {
    val from = tabIndex(initial)
    val to = tabIndex(target)
    return when {
        from != null && to != null -> if (to >= from) PageSlide.FORWARD else PageSlide.BACKWARD
        pop -> PageSlide.BACKWARD
        else -> PageSlide.FORWARD
    }
}

private typealias PageScope = AnimatedContentTransitionScope<NavBackStackEntry>

/** The covered page of a push or pop moves only a quarter of the way, so the new page slides over it. */
private const val COVERED_SHARE = 4

private fun PageScope.slideDirection(pop: Boolean): AnimatedContentTransitionScope.SlideDirection =
    if (pageSlide(initialState.destination.route, targetState.destination.route, pop) == PageSlide.FORWARD) {
        AnimatedContentTransitionScope.SlideDirection.Start
    } else {
        AnimatedContentTransitionScope.SlideDirection.End
    }

private fun PageScope.involvesNonTab(): Boolean =
    tabIndex(initialState.destination.route) == null || tabIndex(targetState.destination.route) == null

/** A page coming in: a fast slide, with no fade. [pop] is true when it is the page under the one that left. */
private fun PageScope.pageEnter(pop: Boolean): EnterTransition =
    slideIntoContainer(
        towards = slideDirection(pop),
        animationSpec = Motion.spec(Motion.PAGE_MILLIS),
        initialOffset = { if (pop && involvesNonTab()) it / COVERED_SHARE else it },
    )

/** A page going out: a fast slide, with no fade; the page that a new one covers only moves a little. */
private fun PageScope.pageExit(pop: Boolean): ExitTransition =
    slideOutOfContainer(
        towards = slideDirection(pop),
        animationSpec = Motion.spec(Motion.PAGE_MILLIS),
        targetOffset = { if (!pop && involvesNonTab()) it / COVERED_SHARE else it },
    )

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

/**
 * Shows the tab [route], keeping each tab's own state. The start tab is under every other one, so going to it is a
 * plain pop, which the host animates like any Back, with Today's own entry (a `launchSingleTop` navigate would pop
 * down to it and then put a copy of its entry in its place).
 */
private fun NavHostController.openTab(route: String) {
    val start = graph.findStartDestination()
    if (start.route == route) {
        popBackStack(start.id, inclusive = false, saveState = true)
    } else {
        navigate(route) {
            popUpTo(start.id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

@Composable
private fun EmptyScreen() {
    Box(Modifier.fillMaxSize())
}
