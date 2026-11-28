package com.dayline.app.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class NavGraphUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val otherDay = LocalDate.of(2026, 11, 20)
    private lateinit var navController: NavHostController

    /** The graph with fake screens. The morph is tested with real cards in [EntryMorphNavTest]. */
    private fun start(
        initialEditor: EditorTarget? = null,
        animations: Boolean = true,
    ) {
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides { animations }) {
                    Graph(clock, initialEditor)
                }
            }
        }
    }

    @Composable
    private fun Graph(
        clock: Clock,
        initialEditor: EditorTarget?,
    ) {
        NavGraph(
            navController = navController,
            clock = clock,
            initialEditor = initialEditor,
            home = { onOpenDay, onOpenEntry, onOpenSearch ->
                Column {
                    Button(onClick = { onOpenDay(otherDay) }) { Text("open day") }
                    Button(onClick = { onOpenEntry(42) }) { Text("open entry") }
                    Button(onClick = onOpenSearch) { Text("open search") }
                }
            },
            search = { onBack, onOpenDay ->
                Column {
                    Text("search screen")
                    Button(onClick = { onOpenDay(otherDay) }) { Text("found day") }
                    Button(onClick = onBack) { Text("search up") }
                }
            },
            calendar = { onOpenDay, onOpenEntry, onNewEntry, onSelectedChange ->
                Column {
                    Text("calendar tab")
                    Button(onClick = { onSelectedChange(otherDay) }) { Text("select day") }
                    Button(onClick = { onSelectedChange(null) }) { Text("clear selection") }
                    Button(onClick = { onOpenDay(otherDay) }) { Text("calendar open day") }
                    Button(onClick = { onOpenEntry(7) }) { Text("calendar open entry") }
                    Button(onClick = { onNewEntry(otherDay) }) { Text("calendar backfill") }
                }
            },
            day = { date, onBack, onOpenEntry, onNewEntry ->
                Column {
                    Text("day $date")
                    Button(onClick = { onNewEntry(date) }) { Text("new on day") }
                    Button(onClick = { onOpenEntry(42) }) { Text("open entry on day") }
                    Button(onClick = onBack) { Text("up") }
                }
            },
            editor = { session ->
                // The contract of the slot: a close request (back, scrim, drag) is handled like the editor does.
                LaunchedEffect(session.closeRequests) { session.closeRequests.collect { session.onClose() } }
                Column {
                    val target = session.target
                    when (target) {
                        is EditorTarget.New -> Text("editor null ${target.date}")
                        is EditorTarget.Entry -> Text("editor ${target.id} $today")
                    }
                    Button(onClick = session.onClose) { Text("close") }
                }
            },
        )
    }

    private fun route() = rule.runOnIdle { navController.currentBackStackEntry?.destination?.route }

    private fun systemBack() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private val hiddenFromAccessibility = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
    private val visibleToAccessibility = SemanticsMatcher.keyNotDefined(SemanticsProperties.HideFromAccessibility)

    @Test
    fun newEntryButtonShowsOnTheFourTabsOnly() {
        start()
        listOf("Today", "Calendar", "Mood", "Settings").forEach {
            rule.onNodeWithText(it).performClick()
            rule.onNodeWithContentDescription("New entry").assertIsDisplayed()
        }
        rule.onNodeWithText("Today").performClick()
        rule.onNodeWithText("open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
        rule.onNodeWithText("Calendar").assertDoesNotExist()
    }

    @Test
    fun newEntryOpensTheDrawerForTodayOverTheCurrentTab() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
        // Not a route: the tab is still the current destination, and its content is still there under the drawer.
        assertEquals(Routes.CALENDAR, route())
        rule.onNodeWithText("calendar tab").assertExists()
    }

    @Test
    fun onCalendarTheNewEntryButtonUsesTheSelectedDay() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
    }

    @Test
    fun onCalendarWithNoSelectionTheNewEntryButtonUsesToday() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithText("clear selection").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
    }

    @Test
    fun theCalendarSelectionDoesNotChangeWhereTheButtonGoesOnOtherTabs() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithText("Today").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
    }

    @Test
    fun theCalendarOpensDaysEntriesAndTheDrawerForBackfill() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("calendar open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.runOnIdle { navController.popBackStack() }
        rule.onNodeWithText("calendar open entry").performClick()
        rule.onNodeWithText("editor 7 $today").assertIsDisplayed()
        assertEquals(Routes.CALENDAR, route())
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("calendar backfill").performClick()
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
        assertEquals(Routes.CALENDAR, route())
    }

    @Test
    fun newEntryOpensTheDrawerForTodayFromHome() {
        start()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertExists()
    }

    @Test
    fun anEntryTapOpensTheDrawerOverHomeAndOverADay() {
        start()
        rule.onNodeWithText("open entry").performClick()
        rule.onNodeWithText("editor 42 $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("open entry on day").performClick()
        rule.onNodeWithText("editor 42 $today").assertIsDisplayed()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("day $otherDay").assertExists()
    }

    @Test
    fun aLaunchLinkToTheEditorOpensTheDrawerOverHome() {
        start(initialEditor = EditorTarget.Entry(9))
        rule.onNodeWithText("editor 9 $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertExists()
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("editor 9 $today").assertDoesNotExist()
    }

    @Test
    fun aLaunchLinkForANewEntryKeepsItsDate() {
        start(initialEditor = EditorTarget.New(otherDay))
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
    }

    @Test
    fun theScreenBehindTheDrawerIsHiddenFromAccessibilityWhileItIsOpen() {
        start()
        rule.onNodeWithTag("behindDrawer").assert(visibleToAccessibility)
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithTag("behindDrawer").assert(hiddenFromAccessibility)
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("behindDrawer").assert(visibleToAccessibility)
    }

    @Test
    fun theSystemBackClosesTheDrawerWithoutLeavingTheScreenBehindIt() {
        start()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("open entry on day").performClick()
        // The tap's state change is composed on the next frame; Back must not arrive before the drawer is there.
        rule.waitForIdle()
        systemBack()
        rule.waitForIdle()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("editor 42 $today").assertDoesNotExist()
    }

    @Test
    fun aStripDayOpensTheDayScreenWithItsDate() {
        start()
        rule.onNodeWithText("open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
    }

    @Test
    fun aMalformedOrFutureDayDateFallsBackToToday() {
        start()
        rule.runOnIdle { navController.navigate("day/not-a-date") }
        rule.onNodeWithText("day $today").assertIsDisplayed()
        rule.runOnIdle { navController.navigate("day/2999-01-01") }
        rule.onNodeWithText("day $today").assertIsDisplayed()
    }

    @Test
    fun theNewEntryButtonOnADayOpensTheDrawerForThatDay() {
        start()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("new on day").performClick()
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
        assertEquals(Routes.DAY_PATTERN, route())
    }

    @Test
    fun doubleTappingUpGoesBackOneScreenNotTwo() {
        start()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("up").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertIsDisplayed()
    }

    @Test
    fun closingTheDrawerTwiceNeverPopsTheScreenBehindIt() {
        start()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("new on day").performClick()
        rule.onNodeWithText("close").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
    }

    @Test
    fun doubleTappingAnEntryOpensTheDrawerOnce() {
        start()
        rule.onNodeWithText("open entry").performTouchInput { doubleClick() }
        rule.waitForIdle()
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("editor 42 $today").assertDoesNotExist()
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun searchOpensFromHomeWithoutABottomBar() {
        start()
        rule.onNodeWithText("open search").performClick()
        assertEquals(Routes.SEARCH, route())
        rule.onNodeWithText("search screen").assertIsDisplayed()
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
        rule.onNodeWithText("Calendar").assertDoesNotExist()
    }

    @Test
    fun aSearchResultOpensItsDayAndBackReturnsToSearch() {
        start()
        rule.onNodeWithText("open search").performClick()
        rule.onNodeWithText("found day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.SEARCH, route())
        rule.onNodeWithText("search up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
    }
}
