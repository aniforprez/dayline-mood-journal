package com.dayline.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Home pages through the week's days up to today: a drag slides the neighbouring day in beside it, strip taps and
 * the accessibility actions move the pager, and the header follows the day it settles on.
 */
class HomeDaySwipeTest {
    @get:Rule
    val rule = createComposeRule()

    // Mon 23 to Sun 29 November 2026; today is the Wednesday.
    private val monday = LocalDate.of(2026, 11, 23)
    private val tuesday = monday.plusDays(1)
    private val today = monday.plusDays(2)

    private val prompt = "How are you feeling now?"

    private fun entry(
        id: Long,
        date: LocalDate,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, date, time, text, Instant.EPOCH, Instant.EPOCH), null)

    /** Monday is empty, Tuesday and today have an entry each. */
    private var days: Map<LocalDate, List<DayItem>> =
        mapOf(
            tuesday to listOf(entry(2, tuesday, "Tuesday lunch")),
            today to listOf(entry(1, today, "Morning walk")),
        )

    /** What the view model holds: the selected day, which only [HomeContent]'s callback changes. */
    private var selected by mutableStateOf(today)
    private val selections = mutableListOf<LocalDate>()

    /** The view model's week: today, the first day of the week, and whether the first read is done. */
    private var todayDate by mutableStateOf(today)
    private var weekStart by mutableStateOf(monday)
    private var loaded by mutableStateOf(true)

    private fun state(): HomeUi {
        val week = (0..6L).map { weekStart.plusDays(it) }
        return HomeUi(
            week =
                week.map { date ->
                    DayOverview(date, days[date].orEmpty().size, null, isExplicit = false, isFuture = date > todayDate)
                },
            items = days[selected].orEmpty(),
            todayDate = todayDate,
            loaded = loaded,
            selectedDate = selected,
            itemsByDate = week.filter { it <= todayDate }.associateWith { days[it].orEmpty() },
        )
    }

    @Composable
    private fun Home(
        animations: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
            CompositionLocalProvider(
                LocalAnimationsEnabled provides { animations },
                LocalLayoutDirection provides direction,
            ) {
                HomeContent(
                    state = state(),
                    confirmations = emptyFlow(),
                    pendingDeletions = emptyList(),
                    onSelectDay = {
                        selections += it
                        selected = it
                    },
                    onCheckIn = {},
                    onUndo = {},
                    actions = TimelineActions(),
                    onUndoDelete = {},
                    onDismissDelete = {},
                    onSearch = {},
                    modifier = Modifier.size(360.dp, 640.dp),
                )
            }
        }
    }

    private fun show(
        start: LocalDate = today,
        animations: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        selected = start
        rule.setContent { Home(animations, direction) }
    }

    /**
     * The pager is at rest on a page: every placed day's list is either exactly in the day's area or wholly outside
     * it, never part way. (A page the pager keeps but no longer places still reports where it last was.)
     */
    private fun assertPagerAtRest() {
        val area = rule.onNodeWithTag("homeDay").fetchSemanticsNode().boundsInRoot
        val lists =
            rule
                .onAllNodesWithTag("homeList")
                .fetchSemanticsNodes()
                .filter { it.layoutInfo.isPlaced }
                .map { it.boundsInRoot }
        assertTrue("no page shown", lists.any { abs(it.left - area.left) < 1f })
        lists.forEach { page ->
            val offset = abs(page.left - area.left)
            assertTrue("a page is $offset px off: $page in $area", offset < 1f || offset >= area.width - 1f)
        }
    }

    /** The header is one merged heading; its parts are looked up in the unmerged tree. */
    private fun headerText(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)

    private fun swipeDay(right: Boolean) {
        rule.onNodeWithTag("homeDay").performTouchInput { if (right) swipeRight() else swipeLeft() }
        rule.waitForIdle()
    }

    @Test
    fun aSwipeRightSlidesToYesterday() {
        show()
        headerText("Wednesday").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()

        swipeDay(right = true)

        assertEquals(listOf(tuesday), selections)
        headerText("24").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertDoesNotExist()
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()
        rule.onAllNodesWithTag("weekDay")[2].assertIsNotSelected()
    }

    @Test
    fun aSwipeLeftOnTodayDoesNothing() {
        show()
        swipeDay(right = false)
        assertTrue(selections.isEmpty())
        headerText("Wednesday").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
    }

    @Test
    fun aSwipeRightOnTheFirstDayOfTheWeekDoesNothingAndASwipeLeftGoesForward() {
        show(start = monday)
        swipeDay(right = true)
        assertTrue(selections.isEmpty())
        swipeDay(right = false)
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
    }

    @Test
    fun rightToLeftTheSwipesAreMirrored() {
        show(direction = LayoutDirection.Rtl)
        swipeDay(right = true)
        assertTrue("a swipe right is towards today", selections.isEmpty())
        swipeDay(right = false)
        assertEquals(listOf(tuesday), selections)
    }

    @Test
    fun tappingAPastDayInTheStripSelectsIt() {
        show()
        rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        assertEquals(listOf(monday), selections)
        rule.onAllNodesWithTag("weekDay")[0].assertIsSelected()
        headerText("Monday").assertIsDisplayed()
        // Tapping today, always in the strip, comes back.
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        assertEquals(listOf(monday, today), selections)
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
    }

    @Test
    fun theNowPromptIsOnTodayOnlyAndAnEmptyPastDaySaysNothingOnThisDay() {
        show()
        rule.onNodeWithText(prompt).assertIsDisplayed()

        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText(prompt).assertDoesNotExist()

        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        rule.onNodeWithText("Nothing yet today").assertDoesNotExist()
        rule.onNodeWithText(prompt).assertDoesNotExist()

        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        rule.onNodeWithText(prompt).assertIsDisplayed()
    }

    private fun dayActions(): List<CustomAccessibilityAction> =
        rule
            .onNodeWithTag("homeDay")
            .fetchSemanticsNode()
            .config
            .getOrElse(SemanticsActions.CustomActions) { emptyList() }

    private fun performDayAction(label: String) {
        val action = dayActions().first { it.label == label }
        rule.runOnUiThread { action.action() }
        rule.waitForIdle()
    }

    @Test
    fun previousAndNextDayAreAccessibilityActionsWithinTheWeekUpToToday() {
        show()
        assertEquals(listOf("Previous day"), dayActions().map { it.label })

        performDayAction("Previous day")
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        assertEquals(listOf("Previous day", "Next day"), dayActions().map { it.label })

        performDayAction("Previous day")
        assertEquals(listOf("Next day"), dayActions().map { it.label })

        performDayAction("Next day")
        performDayAction("Next day")
        assertEquals(listOf(tuesday, monday, tuesday, today), selections)
        rule.onNodeWithText(prompt).assertIsDisplayed()
    }

    /** "Tuesday, November 24, 2026 timeline": what TalkBack reads when it lands on the day's region. */
    private fun timelineLabel(date: LocalDate) =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()).format(date) + " timeline"

    @Test
    fun theTimelineRegionHasADayLabelSoTalkBackCanFocusItAndItsChildrenStaySeparate() {
        show(start = tuesday)
        val region = rule.onNodeWithTag("homeDay")
        region.assertContentDescriptionEquals(timelineLabel(tuesday))
        assertEquals(listOf("Previous day", "Next day"), dayActions().map { it.label })
        // Not merged: each card stays its own focus stop.
        assertFalse(region.fetchSemanticsNode().config.isMergingSemanticsOfDescendants)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()

        performDayAction("Previous day")
        region.assertContentDescriptionEquals(timelineLabel(monday))
        performDayAction("Next day")
        region.assertContentDescriptionEquals(timelineLabel(tuesday))
        assertEquals(listOf(monday, tuesday), selections)
    }

    @Test
    fun scrollingALongDayUpAndDownNeverChangesTheDay() {
        days = mapOf(tuesday to (1..12L).map { entry(it, tuesday, "Entry $it", LocalTime.of(6 + it.toInt(), 0)) })
        show(start = tuesday)
        val list = rule.onNodeWithTag("homeList")
        list.performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithText("Entry 1").assertIsDisplayed()
        list.performTouchInput { swipeUp() }
        rule.waitForIdle()
        // A thumb is never straight: up and a little sideways is still a scroll.
        list.performTouchInput { swipe(center, center.copy(x = center.x + 60f, y = center.y - 500f), 300) }
        list.performTouchInput { swipe(center, center.copy(x = center.x - 60f, y = center.y + 500f), 300) }
        rule.waitForIdle()
        assertTrue(selections.isEmpty())
        headerText("Tuesday").assertIsDisplayed()
    }

    private fun bounds(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    private fun exists(text: String) =
        rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /**
     * Drags the day sideways by [share] of its width, slowly, and holds still before letting go, so the release has
     * no speed and only the distance counts. With [release] false the finger stays down.
     */
    private fun slowDrag(
        share: Float,
        release: Boolean = true,
    ) {
        rule.onNodeWithTag("homeDay").performTouchInput {
            down(center)
            repeat(DRAG_STEPS) {
                advanceEventTime(DRAG_STEP_MILLIS)
                moveBy(Offset(width * share / DRAG_STEPS, 0f))
            }
            if (release) {
                advanceEventTime(HOLD_MILLIS)
                up()
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun aPartialDragShowsBothDaysSideBySideAndAShortOneSnapsBack() {
        show()
        slowDrag(0.3f, release = false)

        // Yesterday slides in from the left, beside today, with its content already there.
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        val yesterday = bounds("Tuesday lunch")
        val today = bounds("Morning walk")
        assertTrue("$yesterday is left of $today", yesterday.right <= today.left)
        // Only today's page asks how you feel.
        assertEquals(1, rule.onAllNodesWithText(prompt).fetchSemanticsNodes().size)
        assertTrue(bounds(prompt).left >= yesterday.right)
        // The header and the strip wait for the pager to settle.
        assertTrue(selections.isEmpty())
        headerText("Wednesday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()

        rule.onNodeWithTag("homeDay").performTouchInput {
            advanceEventTime(HOLD_MILLIS)
            up()
        }
        rule.waitForIdle()

        assertTrue(selections.isEmpty())
        // The pager may keep the page it just showed, off screen.
        rule.onNodeWithText("Tuesday lunch").assertIsNotDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        headerText("Wednesday").assertIsDisplayed()
    }

    @Test
    fun aSlowDragPastHalfSnapsToTheNeighbour() {
        show()
        slowDrag(0.6f)
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertDoesNotExist()
        headerText("Tuesday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()
    }

    @Test
    fun aShortFlingSnapsToTheNeighbour() {
        show()
        rule.onNodeWithTag("homeDay").performTouchInput {
            swipe(center, center.copy(x = center.x + width * 0.2f), FLING_MILLIS)
        }
        rule.waitForIdle()
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
    }

    @Test
    fun aStripTapSeveralDaysAwaySlidesPastTheDaysBetweenAndTheHeaderSwitchesAtTheStart() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        repeat(START_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        // The slide has only just begun: today is still on screen, but the header and strip are on Monday.
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        assertTrue("the header shows the target day", exists("Monday"))
        rule.onAllNodesWithTag("weekDay")[0].assertIsSelected()
        var sawTuesday = false
        repeat(SLIDE_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            sawTuesday = sawTuesday || exists("Tuesday lunch")
            // Tuesday's page slides past, but the header never shows it.
            assertFalse("the header stays on the target", exists("Tuesday"))
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        assertEquals(listOf(monday), selections)
        assertTrue("Tuesday's page slides past on the way", sawTuesday)
        headerText("Monday").assertIsDisplayed()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[0].assertIsSelected()
    }

    @Test
    fun afterADragPastHalfTheHeaderSwitchesAsTheFingerLiftsBeforeTheSnapEnds() {
        show()
        rule.mainClock.autoAdvance = false
        slowDrag(0.6f, release = false)
        repeat(START_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        // Past half, but the finger is still down: nothing changes yet.
        headerText("Wednesday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()

        rule.onNodeWithTag("homeDay").performTouchInput {
            advanceEventTime(HOLD_MILLIS)
            up()
        }
        repeat(START_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        // The pager is still on its way (today's page is still in view, nothing reported), the header is not.
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        assertTrue(selections.isEmpty())
        assertTrue("the header shows the day the pager heads for", exists("Tuesday"))
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf(tuesday), selections)
        headerText("Tuesday").assertIsDisplayed()
        assertFalse(exists("Wednesday"))
    }

    @Test
    fun afterAShortFlingTheHeaderSwitchesAsTheFingerLiftsWhileTheFlingCarriesTheDayIn() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("homeDay").performTouchInput {
            down(center)
            repeat(FLING_STEPS) {
                advanceEventTime(FLING_MILLIS / FLING_STEPS)
                moveBy(Offset(width * 0.2f / FLING_STEPS, 0f))
            }
            // Let go while moving: a fling. (A pause before lifting would leave no speed, and it would snap back.)
            up()
        }
        var frames = 0
        advanceUntil { exists("Tuesday").also { if (!it) frames++ } }
        // Today's page is still in view and nothing is reported yet, but the header and strip are already on Tuesday.
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        assertTrue(selections.isEmpty())
        assertTrue("switched $frames frames after the lift", frames <= START_FRAMES)
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(listOf(tuesday), selections)
        headerText("Tuesday").assertIsDisplayed()
    }

    @Test
    fun aShortDragThatSnapsBackKeepsTheDayInTheHeaderThroughout() {
        show()
        rule.mainClock.autoAdvance = false
        slowDrag(0.3f)
        repeat(SLIDE_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            assertFalse("the header never shows Tuesday", exists("Tuesday"))
            rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(selections.isEmpty())
        headerText("Wednesday").assertIsDisplayed()
    }

    @Test
    fun theHeaderDateCrossfades() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        advanceUntil { exists("Tuesday") }
        rule.mainClock.advanceTimeBy(Motion.PAGE_MILLIS / 2L)
        // Half way through the fade, both dates are there.
        assertTrue(exists("Tuesday") && exists("Wednesday"))
        rule.mainClock.advanceTimeBy(Motion.PAGE_MILLIS.toLong())
        assertFalse(exists("Wednesday"))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        headerText("Tuesday").assertIsDisplayed()
    }

    @Test
    fun withAnimationsOffAStripTapJumpsToTheDay() {
        show(animations = false)
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        var sawTuesday = false
        repeat(JUMP_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            sawTuesday = sawTuesday || exists("Tuesday lunch")
        }
        assertFalse("nothing slides past", sawTuesday)
        rule.onNodeWithText("Morning walk").assertDoesNotExist()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        headerText("Monday").assertIsDisplayed()
        assertFalse("no fade: the old date is gone at once", exists("Wednesday"))
    }

    /** Advances frames until [condition] holds; fails after [SLIDE_FRAMES]. */
    private fun advanceUntil(condition: () -> Boolean) {
        repeat(SLIDE_FRAMES) {
            if (condition()) return
            rule.mainClock.advanceTimeByFrame()
        }
        error("condition not met in $SLIDE_FRAMES frames")
    }

    /**
     * Taps the strip's Monday from today and stops the slide where Tuesday's page is more than half way in: the
     * pager's current page, but not at rest. (The card sits less than a quarter of the width into its page.)
     */
    private fun slideTowardsMondayUntilTuesdayIsCurrent() {
        val area = rule.onNodeWithTag("homeDay").fetchSemanticsNode().boundsInRoot
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        advanceUntil { exists("Tuesday lunch") && bounds("Tuesday lunch").left > area.left - area.width / 4 }
    }

    @Test
    fun aStripTapDuringASlideRetargetsItAndThePagerComesToRestOnTheNewDay() {
        show()
        slideTowardsMondayUntilTuesdayIsCurrent()
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        assertPagerAtRest()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        assertEquals(tuesday, selected)
    }

    @Test
    fun aStripTapBackDuringASlideIsNotOverwrittenByTheDayThePagerWasPassing() {
        show()
        slideTowardsMondayUntilTuesdayIsCurrent()
        // Back to today: the slide turns round, and Tuesday, where it turned, is never reported as settled.
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        assertPagerAtRest()
        assertEquals(listOf(monday, today), selections)
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        headerText("Wednesday").assertIsDisplayed()
    }

    @Test
    fun thePagerFollowsTheWeekWhenItChangesUnderIt() {
        val thursday = today.plusDays(1)
        days = days + (thursday to listOf(entry(3, thursday, "Thursday swim")))
        show()

        // Midnight: today is Thursday, in the same week, and the selection follows it.
        rule.runOnUiThread {
            todayDate = thursday
            selected = thursday
        }
        rule.waitForIdle()
        assertPagerAtRest()
        rule.onNodeWithText("Thursday swim").assertIsDisplayed()
        rule.onNodeWithText(prompt).assertIsDisplayed()
        headerText("Thursday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[3].assertIsSelected()

        // A past day picked, then the week starts on Sunday instead: every page moves one place on.
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.waitForIdle()
        rule.runOnUiThread { weekStart = monday.minusDays(1) }
        rule.waitForIdle()
        assertPagerAtRest()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()
        assertEquals(tuesday, selected)

        // Midnight into a new week: only its first day, today, is left.
        val nextMonday = monday.plusDays(7)
        rule.runOnUiThread {
            weekStart = nextMonday
            todayDate = nextMonday
            selected = nextMonday
        }
        rule.waitForIdle()
        assertPagerAtRest()
        rule.onNodeWithText(prompt).assertIsDisplayed()
        headerText("Monday").assertIsDisplayed()
        assertEquals(nextMonday, selected)
    }

    @Test
    fun afterRotationThePagerShowsTheRestoredDayAndTheHeaderMatches() {
        val restoration = StateRestorationTester(rule)
        selected = today
        restoration.setContent { Home() }
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()

        // The view model comes back with the saved selection, but its first state is not loaded yet.
        rule.runOnUiThread { loaded = false }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnUiThread { loaded = true }
        rule.waitForIdle()

        assertPagerAtRest()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        headerText("Monday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[0].assertIsSelected()
        assertEquals(listOf(monday), selections)
    }

    @Test
    fun afterRotationAPagerSavedOnAnotherDayFollowsTheRestoredSelection() {
        val restoration = StateRestorationTester(rule)
        selected = today
        restoration.setContent { Home() }
        // The pager saves today's page, but the view model comes back with another day: the selection wins.
        rule.runOnUiThread { loaded = false }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnUiThread {
            selected = tuesday
            loaded = true
        }
        rule.waitForIdle()

        assertPagerAtRest()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        assertEquals(tuesday, selected)
    }

    private companion object {
        const val DRAG_STEPS = 10
        const val DRAG_STEP_MILLIS = 50L
        const val HOLD_MILLIS = 300L
        const val FLING_MILLIS = 60L
        const val FLING_STEPS = 4

        /** Frames enough to see a slide over two pages begin and end. */
        const val SLIDE_FRAMES = 60

        /** Frames for a jump: the tap's recomposition, the scroll, and its layout. */
        const val JUMP_FRAMES = 3

        /** Frames for a tap or a lift to reach the header: the recomposition, the slide's start, and its layout. */
        const val START_FRAMES = 3
    }
}
