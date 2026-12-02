package com.dayline.app.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** The graph with fake screens. Saving is tested with the real editor and cards in [SimpleSaveNavTest]. */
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
            mood = { Text("mood tab") },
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
    fun theSystemBackClosesTheSheetWithoutLeavingTheScreenBehindIt() {
        start()
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("open entry on day").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("editor 42 $today").assertIsDisplayed()
        // The sheet is a window of its own: its Back (full height to half to hidden) never reaches the NavHost.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(BACKS_TO_CLOSE_SHEET) {
            if (rule.onAllNodesWithText("editor 42 $today").fetchSemanticsNodes().isNotEmpty()) {
                automation.executeShellCommand("input keyevent KEYCODE_BACK").close()
                Thread.sleep(BACK_SETTLE_MILLIS)
                rule.waitForIdle()
            }
        }
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) {
            rule.onAllNodesWithText("editor 42 $today").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(Routes.DAY_PATTERN, route())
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

    /**
     * The left edge of [text] on each of the next frames of a transition started with the clock paused. It is the
     * node's real place, not its bounds in the root, which are clipped to the screen: a page coming in from the left
     * would read 0 until it is fully in.
     */
    private fun leftEdges(text: String): List<Float> {
        val seen = mutableListOf<Float>()
        repeat(TRANSITION_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { restLeft(text) }.getOrNull()?.let { seen += it }
        }
        return seen
    }

    @Test
    fun aTabToTheRightSlidesInFromTheRightAndTodayOnTheLeftSlidesInFromTheLeft() {
        start()
        rule.waitForIdle()
        val todayRest = restLeft("open day")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Calendar").performClick()
        val inFromRight = leftEdges("calendar tab")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val calendarRest = restLeft("calendar tab")
        assertTrue("the first frames are off to the right: $inFromRight", inFromRight.first() > calendarRest + 1f)
        assertTrue("it slides in: $inFromRight", inFromRight.zipWithNext().all { (a, b) -> b <= a + 1f })
        assertEquals(calendarRest, inFromRight.last(), 1f)

        // Today, the start tab, is on the left: it comes in from the left, moving right.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Today").performClick()
        val inFromLeft = leftEdges("open day")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("the first frames are off to the left: $inFromLeft", inFromLeft.first() < todayRest - 1f)
        assertTrue("it moves right: $inFromLeft", inFromLeft.zipWithNext().all { (a, b) -> b >= a - 1f })
        assertEquals(todayRest, inFromLeft.last(), 1f)
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun moodToCalendarOnItsLeftSlidesTheCalendarInFromTheLeft() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.waitForIdle()
        val calendarRest = restLeft("calendar tab")
        rule.onNodeWithText("Mood").performClick()
        rule.waitForIdle()
        assertEquals(Routes.MOOD, route())

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Calendar").performClick()
        val inFromLeft = leftEdges("calendar tab")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("the first frames are off to the left: $inFromLeft", inFromLeft.first() < calendarRest - 1f)
        assertTrue("it moves right: $inFromLeft", inFromLeft.zipWithNext().all { (a, b) -> b >= a - 1f })
        assertEquals(calendarRest, inFromLeft.last(), 1f)
        assertEquals(Routes.CALENDAR, route())
    }

    private fun restLeft(text: String): Float =
        rule
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .positionInRoot.x

    @Test
    fun aDayPushesInFromTheRightAndPopsOutToTheRight() {
        start()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("open day").performClick()
        val pushed = leftEdges("day $otherDay")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val rest = restLeft("day $otherDay")
        assertTrue("it starts off to the right: $pushed", pushed.first() > rest + 1f)
        assertEquals(rest, pushed.last(), 1f)

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("up").performClick()
        val popped = leftEdges("day $otherDay")
        assertTrue("it leaves to the right: $popped", popped.zipWithNext().all { (a, b) -> b >= a - 1f })
        assertTrue("and gets there: ${popped.lastOrNull()}", popped.isEmpty() || popped.last() > rest + 1f)
    }

    private companion object {
        const val TRANSITION_FRAMES = 40
        const val BACKS_TO_CLOSE_SHEET = 3
        const val BACK_SETTLE_MILLIS = 500L
        const val CLOSE_TIMEOUT_MILLIS = 5_000L
    }
}
