package com.dayline.app.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    /** The link the graph is asked to open, as MainActivity holds it; the graph clears it once handled. */
    private var link by mutableStateOf<DeepLinkRequest?>(null)

    /** The graph with fake screens. Saving is tested with the real editor and cards in [SimpleSaveNavTest]. */
    private fun start(
        deepLink: DeepLinkRequest? = null,
        animations: Boolean = true,
    ) {
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        link = deepLink
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides { animations }) {
                    Graph(clock)
                }
            }
        }
    }

    @Composable
    private fun Graph(clock: Clock) {
        NavGraph(
            navController = navController,
            clock = clock,
            deepLink = link,
            onConsumeDeepLink = { link = null },
            home = { onSelectedChange, onOpenEntry, onOpenSearch ->
                Column {
                    // Home no longer opens a day; the tests reach the Day screen as Calendar, Mood or Search would.
                    Button(onClick = { navController.navigate(Routes.day(otherDay)) }) { Text("open day") }
                    Button(onClick = { onSelectedChange(otherDay) }) { Text("select home day") }
                    Button(onClick = { onSelectedChange(null) }) { Text("select home today") }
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
    fun aLaunchLinkToAnEntryOpensTheDrawerOverHome() {
        start(deepLink = DeepLinkRequest.Entry(9))
        rule.onNodeWithText("editor 9 $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertExists()
        assertNull("handled links are cleared", link)
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("editor 9 $today").assertDoesNotExist()
    }

    @Test
    fun aLaunchLinkForANewEntryOpensTheDrawerForTodayOverHome() {
        start(deepLink = DeepLinkRequest.NewEntry())
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        assertNull(link)
    }

    @Test
    fun aNewEntryLinkWhileRunningOpensTheDrawerOverTheCurrentTab() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.waitForIdle()
        rule.runOnIdle { link = DeepLinkRequest.NewEntry() }
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
        assertEquals(Routes.CALENDAR, route())
        assertNull(link)
    }

    @Test
    fun aDayLinkOpensTheDayScreen() {
        start(deepLink = DeepLinkRequest.Day(otherDay))
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
        assertEquals(Routes.DAY_PATTERN, route())
        assertNull(link)
    }

    @Test
    fun aDayLinkWhileThatDayIsShownDoesNotStackAnotherCopy() {
        start(deepLink = DeepLinkRequest.Day(otherDay))
        rule.waitForIdle()
        rule.runOnIdle { link = DeepLinkRequest.Day(otherDay) }
        rule.waitForIdle()
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun aHomeLinkShowsTheHomeTabFromAnywhere() {
        start()
        rule.onNodeWithText("Mood").performClick()
        rule.waitForIdle()
        rule.runOnIdle { link = DeepLinkRequest.Home }
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertIsDisplayed()
        assertNull(link)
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
    fun onHomeTheNewEntryButtonUsesTheSelectedDayAndTodayAgainOnceTodayIsSelected() {
        start()
        rule.onNodeWithText("select home day").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("select home today").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
    }

    @Test
    fun theHomeSelectionDoesNotChangeWhereTheButtonGoesOnOtherTabs() {
        start()
        rule.onNodeWithText("select home day").performClick()
        rule.onNodeWithText("Mood").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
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
        // The Day is in. The second tap comes while it fades out, and lands on the page under it, which is not
        // resumed yet, so it does nothing.
        rule.waitForIdle()
        rule.onNodeWithText("up").performTouchInput { doubleClick(delayMillis = DOUBLE_TAP_GAP_MILLIS) }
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

    /** The node's real place in the root (its bounds are clipped to the screen). */
    private fun restLeft(text: String): Float =
        rule
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .positionInRoot.x

    /**
     * Runs [change] with the clock paused and steps to the middle of the page change by hand. Then the page coming
     * in ([incoming]) is where it will end up (it fades in place) and the page going out ([outgoing])
     * is still there (a crossfade, not a cut).
     */
    private fun assertCrossfadesInPlace(
        incoming: String,
        outgoing: String,
        restOfIncoming: Float,
        change: () -> Unit,
    ) {
        rule.mainClock.autoAdvance = false
        change()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.PAGE_MILLIS / 2L)
        assertEquals("the incoming page is already at its resting place", restOfIncoming, restLeft(incoming), 0.5f)
        rule.onNodeWithText(outgoing).assertExists()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText(outgoing).assertDoesNotExist()
        assertEquals(restOfIncoming, restLeft(incoming), 0.5f)
    }

    @Test
    fun switchingTabsFadesInPlaceInBothDirections() {
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.waitForIdle()
        val calendarRest = restLeft("calendar tab")
        rule.onNodeWithText("Today").performClick()
        rule.waitForIdle()
        val todayRest = restLeft("open day")
        // A tab to the right, then Today on the left (a plain pop).
        assertCrossfadesInPlace("calendar tab", "open day", calendarRest) {
            rule.onNodeWithText("Calendar").performClick()
        }
        assertCrossfadesInPlace("open day", "calendar tab", todayRest) {
            rule.onNodeWithText("Today").performClick()
        }
        assertEquals(Routes.HOME, route())
    }

    private fun rootWidth(): Int =
        rule
            .onRoot()
            .fetchSemanticsNode()
            .size.width

    /** Where the Day page rests, found by opening it with animations running to the end and coming back. */
    private fun dayRestLeft(): Float {
        rule.onNodeWithText("open day").performClick()
        rule.waitForIdle()
        val rest = restLeft("day $otherDay")
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        return rest
    }

    @Test
    fun aDayFadesAndSlidesInFromTheEndAndBackOutTowardsIt() {
        start()
        rule.waitForIdle()
        val dayRest = dayRestLeft()
        val homeRest = restLeft("open day")
        val tenth = rootWidth() / SLIDE_FRACTION

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("open day").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.DETAIL_MILLIS / 4L)
        val opening = restLeft("day $otherDay")
        assertTrue("the Day page is to the end side of its rest: $opening vs $dayRest", opening > dayRest)
        assertTrue("by at most a tenth of the width: $opening", opening - dayRest <= tenth + 0.5f)
        assertEquals("the page underneath does not slide", homeRest, restLeft("open day"), 0.5f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(dayRest, restLeft("day $otherDay"), 0.5f)

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("up").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.DETAIL_MILLIS * 3 / 4L)
        val leaving = restLeft("day $otherDay")
        assertTrue("the Day page has moved towards the end: $leaving vs $dayRest", leaving > dayRest)
        assertTrue("by at most a tenth of the width: $leaving", leaving - dayRest <= tenth + 0.5f)
        assertEquals("the page underneath does not slide", homeRest, restLeft("open day"), 0.5f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("day $otherDay").assertDoesNotExist()
    }

    @Test
    fun searchSlidesInTheSameWay() {
        start()
        rule.waitForIdle()
        rule.onNodeWithText("open search").performClick()
        rule.waitForIdle()
        val searchRest = restLeft("search screen")
        rule.onNodeWithText("search up").performClick()
        rule.waitForIdle()

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("open search").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.DETAIL_MILLIS / 4L)
        val opening = restLeft("search screen")
        assertTrue("Search is to the end side of its rest: $opening vs $searchRest", opening > searchRest)
        assertTrue("by at most a tenth of the width", opening - searchRest <= rootWidth() / SLIDE_FRACTION + 0.5f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(searchRest, restLeft("search screen"), 0.5f)
    }

    @Test
    fun withAnimationsOffTheDayIsAtRestOnTheFirstFrame() {
        start(animations = false)
        rule.waitForIdle()
        val dayRest = dayRestLeft()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("open day").performClick()
        // The graph takes a frame or two to compose the new page; from the frame it exists it is at rest.
        var frames = 0
        while (rule.onAllNodesWithText("day $otherDay").fetchSemanticsNodes().isEmpty() && frames++ < MAX_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
        }
        assertEquals(dayRest, restLeft("day $otherDay"), 0.5f)
        rule.mainClock.autoAdvance = true
    }

    private companion object {
        const val SLIDE_FRACTION = 10f
        const val MAX_FRAMES = 5
        const val DOUBLE_TAP_GAP_MILLIS = 40L
        const val BACKS_TO_CLOSE_SHEET = 3
        const val BACK_SETTLE_MILLIS = 500L
        const val CLOSE_TIMEOUT_MILLIS = 5_000L
    }
}
