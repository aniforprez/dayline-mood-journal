package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

/**
 * The Calendar's day section: swiping between days, the slide of a one-day change against the fade of a jump, the
 * Today button and the rounded press highlight of a day cell. The screen is driven like the view model drives it: a
 * day shown by [CalendarActions.onShowDay] (or selected) rebuilds the state for that day.
 */
class CalendarSwipeTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val busyDay = LocalDate.of(2026, 11, 10)
    private val emptyDay = LocalDate.of(2026, 11, 12)
    private val granularityOfState = Granularity.MONTH

    private fun monthUi(
        selected: LocalDate?,
        month: YearMonth = YearMonth.of(2026, 11),
        neighbours: Map<LocalDate, List<DayItem>> = emptyMap(),
    ): CalendarUi {
        val weeks =
            monthWeeks(month, DayOfWeek.MONDAY).map { week ->
                week.map { date -> date?.let { CalendarDay(it, 0) } }
            }
        return CalendarUi(
            period = Periods.containing(month.atDay(1), granularityOfState, DayOfWeek.MONDAY),
            today = today,
            canGoNext = month < YearMonth.from(today),
            daysWritten = 0,
            daysCounted = 23,
            entryCount = 0,
            body =
                CalendarBody.Month(
                    weeks,
                    selected?.takeIf { YearMonth.from(it) == month },
                    emptyList(),
                    neighbours,
                ),
        )
    }

    private fun weekUi(
        containing: LocalDate,
        granularity: Granularity = Granularity.WEEK,
    ): CalendarUi {
        val period = Periods.containing(containing, granularity, DayOfWeek.MONDAY)
        val days = (0..6).map { WeekDay(period.start.plusDays(it.toLong()), emptyList()) }
        return CalendarUi(period, today, today !in period, 0, 1, 0, CalendarBody.Week(days))
    }

    private var state by mutableStateOf(monthUi(busyDay))
    private val shown = mutableListOf<LocalDate>()
    private var animations = true
    private var layoutDirection = LayoutDirection.Ltr

    /** Follows the way the view model does: showing a day selects it, in whichever month it is. */
    private fun follow(date: LocalDate) {
        shown += date
        state = monthUi(date, YearMonth.from(date))
    }

    private fun show() {
        rule.setContent {
            CompositionLocalProvider(
                LocalAnimationsEnabled provides { animations },
                LocalLayoutDirection provides layoutDirection,
            ) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    Surface {
                        CalendarContent(
                            state = state,
                            pendingDeletions = emptyList(),
                            actions =
                                CalendarActions(
                                    onSelect = { follow(it) },
                                    onShowDay = { follow(it) },
                                ),
                            modifier = Modifier.size(360.dp, 640.dp),
                            firstDay = DayOfWeek.MONDAY,
                        )
                    }
                }
            }
        }
    }

    private val headingFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())

    private fun heading(date: LocalDate) =
        rule.onNode(
            hasTestTag("selectedDate") and hasText(headingFormat.format(date)),
        )

    private fun headingLeft(date: LocalDate) = heading(date).getUnclippedBoundsInRoot().left

    private fun block() = rule.onNodeWithTag("selectedDayBlock")

    /** Scrolls the day by touch until the header, the stats and the grid have slid away (the day area is small). */
    private fun showBlockAtTop() = repeat(4) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }

    private fun swipe(left: Boolean) {
        block().performTouchInput { if (left) swipeLeft() else swipeRight() }
        rule.waitForIdle()
    }

    @Test
    fun swipingLeftShowsTheNextDay() {
        show()
        swipe(left = true)
        assertEquals(listOf(busyDay.plusDays(1)), shown)
        heading(busyDay.plusDays(1)).assertIsDisplayed()
    }

    @Test
    fun swipingRightShowsThePreviousDay() {
        show()
        swipe(left = false)
        assertEquals(listOf(busyDay.minusDays(1)), shown)
        heading(busyDay.minusDays(1)).assertIsDisplayed()
    }

    @Test
    fun swipingBackOverTheStartOfTheMonthMovesTheGridToTheMonthBefore() {
        state = monthUi(LocalDate.of(2026, 11, 1))
        show()
        swipe(left = false)
        val lastOfOctober = LocalDate.of(2026, 10, 31)
        assertEquals(listOf(lastOfOctober), shown)
        rule.onNodeWithText("October 2026").assertIsDisplayed()
        rule.onNodeWithTag("calendarDay_$lastOfOctober").assertExists()
        rule.onNodeWithTag("calendarDay_2026-11-02").assertDoesNotExist()
        heading(lastOfOctober).assertIsDisplayed()
    }

    @Test
    fun swipingForwardOverTheEndOfAMonthMovesTheGridToTheNextMonth() {
        state = monthUi(LocalDate.of(2026, 10, 31), YearMonth.of(2026, 10))
        show()
        swipe(left = true)
        assertEquals(listOf(LocalDate.of(2026, 11, 1)), shown)
        rule.onNodeWithText("November 2026").assertIsDisplayed()
    }

    @Test
    fun thereIsNoDayAfterToday() {
        state = monthUi(today)
        show()
        swipe(left = true)
        assertTrue("shown $shown", shown.isEmpty())
        heading(today).assertIsDisplayed()
        // The pager has no page for tomorrow: nothing is composed beside today.
        rule.onAllNodes(hasTestTag("selectedDate")).assertCountEquals(1)
    }

    @Test
    fun theDayBeforeTodayCanSwipeToToday() {
        state = monthUi(today.minusDays(1))
        show()
        swipe(left = true)
        assertEquals(listOf(today), shown)
    }

    @Test
    fun rightToLeftMirrorsTheSwipes() {
        layoutDirection = LayoutDirection.Rtl
        show()
        swipe(left = false)
        assertEquals(listOf(busyDay.plusDays(1)), shown)
        swipe(left = true)
        assertEquals(listOf(busyDay.plusDays(1), busyDay), shown)
    }

    @Test
    fun theDayFollowsTheFingerAndSnapsBackWhenLetGoShort() {
        show()
        showBlockAtTop()
        val rest = headingLeft(busyDay)
        rule.mainClock.autoAdvance = false
        val moved = with(rule.density) { 60.dp.toPx() }
        block().performTouchInput {
            down(center)
            // Slowly, so letting go is no fling.
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(-moved, 0f),
                delayMillis = 400,
            )
        }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        val held = headingLeft(busyDay)
        // The day is beside the finger, not left where it was.
        assertEquals("moved by ${rest - held}", 60f, (rest - held).value, 12f)
        block().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(rest.value, headingLeft(busyDay).value, 0.5f)
        assertTrue("a short drag changes no day: $shown", shown.isEmpty())
    }

    /** The new day's heading x on each frame while [change] shows another day, and the x it rests at before. */
    private fun headingXsWhile(
        from: LocalDate,
        to: LocalDate,
    ): Pair<Dp, List<Dp>> {
        state = monthUi(from)
        show()
        showBlockAtTop()
        val before = headingLeft(from)
        rule.mainClock.autoAdvance = false
        state = monthUi(to)
        val seen = mutableListOf<Dp>()
        // The pager composes the day's page once it starts to slide: a frame or two in.
        rule.mainClock.advanceTimeByFrame()
        repeat(FIRST_FRAMES) {
            if (rule
                    .onAllNodes(
                        hasTestTag("selectedDate") and hasText(headingFormat.format(to)),
                    ).fetchSemanticsNodes()
                    .isEmpty()
            ) {
                rule.mainClock.advanceTimeByFrame()
            }
        }
        seen += headingLeft(to)
        repeat(Motion.PAGE_MILLIS * 3 / FRAME_MILLIS.toInt()) {
            rule.mainClock.advanceTimeBy(FRAME_MILLIS)
            seen += headingLeft(to)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return before to seen
    }

    @Test
    fun aChangeToTheNextDaySlidesInFromTheEnd() {
        val (before, seen) = headingXsWhile(busyDay, busyDay.plusDays(1))
        assertTrue("starts to the right of rest: ${seen.first()} vs $before", seen.first() > before + 4.dp)
        assertTrue("ends at rest: ${seen.last()} vs $before", abs(seen.last().value - before.value) < 0.5f)
        assertTrue("moves steadily home", seen.zipWithNext().all { (a, b) -> b <= a })
    }

    @Test
    fun aChangeToTheDayBeforeSlidesInFromTheStart() {
        val (before, seen) = headingXsWhile(busyDay, busyDay.minusDays(1))
        assertTrue("starts to the left of rest: ${seen.first()} vs $before", seen.first() < before - 4.dp)
        assertTrue("ends at rest", abs(seen.last().value - before.value) < 0.5f)
    }

    @Test
    fun aJumpOfSeveralDaysFadesInPlaceWithNoDayBetweenComposed() {
        val to = busyDay.plusDays(9)
        val (before, seen) = headingXsWhile(busyDay, to)
        seen.forEach { assertEquals("the heading never moves sideways", before.value, it.value, 0.5f) }
        (1..8).forEach { heading(busyDay.plusDays(it.toLong())).assertDoesNotExist() }
    }

    @Test
    fun withAnimationsOffAOneDayChangeIsInPlaceAtOnce() {
        animations = false
        val (before, seen) = headingXsWhile(busyDay, busyDay.plusDays(1))
        assertEquals(before.value, seen.first().value, 0.5f)
    }

    @Test
    fun tappingTheDayNextToTheSelectedOneShowsIt() {
        show()
        rule.onNodeWithTag("calendarDay_${busyDay.plusDays(1)}").performClick()
        rule.waitForIdle()
        assertEquals(listOf(busyDay.plusDays(1)), shown)
        showBlockAtTop()
        heading(busyDay.plusDays(1)).assertIsDisplayed()
    }

    // The neighbouring day beside the dragged one.

    private fun note(
        date: LocalDate,
        text: String,
    ) = DayItem.EntryItem(
        EntryEntity(date.toEpochDay(), date, LocalTime.of(9, 0), text, Instant.EPOCH, Instant.EPOCH),
        null,
    )

    private fun neighbours(
        of: LocalDate,
        withNext: Boolean = true,
    ): Map<LocalDate, List<DayItem>> =
        buildMap {
            put(of.minusDays(1), listOf(note(of.minusDays(1), "Before note")))
            if (withNext) put(of.plusDays(1), listOf(note(of.plusDays(1), "After note")))
        }

    /** Presses the day section and drags it [dp] sideways (negative: left), slowly, short of a change; holds it. */
    private fun holdDrag(dp: Float) {
        showBlockAtTop()
        // Let the collapse settle: the day area's position is read when the finger goes down.
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val px = with(rule.density) { dp.dp.toPx() }
        block().performTouchInput {
            down(center)
            moveBy(Offset(px, 0f), delayMillis = 400)
        }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
    }

    private fun release() {
        block().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test
    fun draggingLeftShowsTheNextDayBesideTheDraggedOneAWidthAway() {
        state = monthUi(busyDay, neighbours = neighbours(busyDay))
        show()
        holdDrag(-90f)
        heading(busyDay.plusDays(1)).assertIsDisplayed()
        rule.onNodeWithText("After note").assertIsDisplayed()
        val gap = headingLeft(busyDay.plusDays(1)) - headingLeft(busyDay)
        assertEquals("the next day is one width away", 360f, gap.value, 2f)
        release()
        assertTrue("a short drag changes no day: $shown", shown.isEmpty())
    }

    @Test
    fun draggingRightShowsThePreviousDayBeforeTheDraggedOne() {
        state = monthUi(busyDay, neighbours = neighbours(busyDay))
        show()
        holdDrag(90f)
        rule.onNodeWithText("Before note").assertIsDisplayed()
        val gap = headingLeft(busyDay) - headingLeft(busyDay.minusDays(1))
        assertEquals(360f, gap.value, 2f)
        release()
    }

    @Test
    fun theLastOfTheMonthBeforeShowsBesideTheFirst() {
        val first = LocalDate.of(2026, 11, 1)
        state = monthUi(first, neighbours = neighbours(first))
        show()
        holdDrag(90f)
        // Its heading is still mostly off screen at 90 dp, but it is there, and its entry shows.
        heading(LocalDate.of(2026, 10, 31)).assertExists()
        rule.onNodeWithText("Before note").assertIsDisplayed()
        release()
    }

    @Test
    fun rightToLeftMirrorsThePreview() {
        layoutDirection = LayoutDirection.Rtl
        state = monthUi(busyDay, neighbours = neighbours(busyDay))
        show()
        // Finger to the left is the previous day, which then waits on the right.
        holdDrag(-90f)
        rule.onNodeWithText("Before note").assertIsDisplayed()
        assertTrue(headingLeft(busyDay.minusDays(1)) > headingLeft(busyDay) + 200.dp)
        release()
    }

    // TalkBack: previous and next day.

    private fun dayActions() = block().fetchSemanticsNode().config[SemanticsActions.CustomActions]

    @Test
    fun theDayBlockOffersPreviousAndNextDayActionsThatMoveTheDay() {
        show()
        assertEquals(listOf("Previous day", "Next day"), dayActions().map { it.label })
        rule.runOnUiThread { dayActions().first { it.label == "Next day" }.action() }
        rule.runOnUiThread { dayActions().first { it.label == "Previous day" }.action() }
        assertEquals(listOf(busyDay.plusDays(1), busyDay), shown)
    }

    @Test
    fun theDayBlockOfTodayHasNoNextDayAction() {
        state = monthUi(today)
        show()
        assertEquals(listOf("Previous day"), dayActions().map { it.label })
    }

    // The Today button.

    private fun todayButton() = rule.onAllNodesWithText("Today")

    @Test
    fun todayIsHiddenWhenTheMonthAndTheChosenDayAreToday() {
        state = monthUi(today)
        show()
        todayButton().assertCountEquals(0)
    }

    @Test
    fun todayShowsWhenAnotherDayOfThisMonthIsChosenAndJumpsBackToToday() {
        show()
        todayButton().assertCountEquals(1)
        rule.onNodeWithText("Today").performClick()
        rule.waitForIdle()
        assertEquals(listOf(today), shown)
        todayButton().assertCountEquals(0)
    }

    @Test
    fun todayShowsOnAnotherMonthEvenWithNothingChosen() {
        state = monthUi(null, YearMonth.of(2026, 10))
        show()
        rule.onNodeWithText("Today").assertIsDisplayed().performClick()
        assertEquals(listOf(today), shown)
    }

    @Test
    fun onAWeekTodayShowsOnlyOnAnotherWeek() {
        state = weekUi(today)
        show()
        todayButton().assertCountEquals(0)
        state = weekUi(today.minusDays(7))
        rule.waitForIdle()
        todayButton().assertCountEquals(1)
    }

    @Test
    fun onAYearTodayShowsOnlyOnAnotherYear() {
        state = weekUi(today, Granularity.YEAR).copy(body = CalendarBody.Year(emptyList(), emptyMap()))
        show()
        todayButton().assertCountEquals(0)
        state =
            weekUi(LocalDate.of(2025, 5, 1), Granularity.YEAR).copy(body = CalendarBody.Year(emptyList(), emptyMap()))
        rule.waitForIdle()
        todayButton().assertCountEquals(1)
    }

    @Test
    fun theTodayButtonSitsBetweenThePeriodAndItsArrows() {
        show()
        val label = rule.onNodeWithTag("periodLabel").getUnclippedBoundsInRoot()
        val button = rule.onNodeWithText("Today").getUnclippedBoundsInRoot()
        val previous = rule.onNodeWithTag("periodPrevious").getUnclippedBoundsInRoot()
        assertTrue("label ${label.right} button ${button.left}", label.right <= button.left + 1.dp)
        assertTrue("button ${button.right} previous ${previous.left}", button.right <= previous.left + 1.dp)
        assertTrue("button is ${button.bottom - button.top} tall", button.bottom - button.top >= 48.dp)
    }

    // The press highlight of a day cell.

    private fun pixel(
        date: LocalDate,
        x: Dp,
        y: Dp,
    ): Color {
        val image = rule.onNodeWithTag("calendarDay_$date").captureToImage().toPixelMap()
        val density = rule.density.density
        return image[(x.value * density).toInt(), (y.value * density).toInt()]
    }

    private fun same(
        a: Color,
        b: Color,
    ) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.004f

    @Test
    fun pressingADayCellHighlightsOnlyItsRoundedIndicatorNotTheWholeCell() {
        show()
        val cell = emptyDay
        // Just inside the cell's corner, outside the indicator's rounded corner; and inside the indicator, top middle.
        val corner = pixel(cell, 4.dp, 4.dp)
        val inside = pixel(cell, 24.dp, 4.dp)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("calendarDay_$cell").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(400)
        // The press highlight is a platform ripple drawn on the render thread in real time, which the test clock does
        // not drive: how far it has spread by the capture depends on how busy the device is. So wait, for up to
        // five seconds, until it has reached the indicator, and check the corner at that same moment.
        val until = System.currentTimeMillis() + RIPPLE_WAIT_MILLIS
        var pressedInside = pixel(cell, 24.dp, 4.dp)
        while (same(inside, pressedInside) && System.currentTimeMillis() < until) {
            Thread.sleep(FRAME_MILLIS)
            rule.mainClock.advanceTimeByFrame()
            pressedInside = pixel(cell, 24.dp, 4.dp)
        }
        val pressedCorner = pixel(cell, 4.dp, 4.dp)
        rule.onNodeWithTag("calendarDay_$cell").performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        assertTrue("the cell corner is not highlighted: $corner vs $pressedCorner", same(corner, pressedCorner))
        assertTrue("the indicator is highlighted: $inside vs $pressedInside", !same(inside, pressedInside))
    }

    @Test
    fun theHighlightIsTheIndicatorInsideTheCellAndTheTouchTargetStaysWhole() {
        show()
        val cell = rule.onNodeWithTag("calendarDay_$emptyDay").getUnclippedBoundsInRoot()
        val highlight =
            rule.onNodeWithTag("dayHighlight_$emptyDay", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("indicator ${highlight.width} in cell ${cell.width}", highlight.width < cell.width)
        assertTrue(highlight.left >= cell.left && highlight.right <= cell.right)
        assertTrue("cell is ${cell.bottom - cell.top} tall", cell.bottom - cell.top >= 48.dp)
    }

    private companion object {
        const val FRAME_MILLIS = 16L
        const val RIPPLE_WAIT_MILLIS = 5_000L
        const val FIRST_FRAMES = 4
    }
}
