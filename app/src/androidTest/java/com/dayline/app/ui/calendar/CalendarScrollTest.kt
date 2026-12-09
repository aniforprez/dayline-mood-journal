package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * How far the Month's list scrolls (2026-12-05, user): a short or empty selected day fills the screen and the list
 * cannot scroll; a long day scrolls to its last row and the bottom padding, no further.
 */
class CalendarScrollTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val busyDay = LocalDate.of(2026, 11, 10)
    private val emptyDay = LocalDate.of(2026, 11, 12)
    private var state by mutableStateOf(ui(busyDay, longDay()))

    private fun longDay() =
        (1..12).map { index ->
            val time = LocalTime.of(6 + index, 0)
            val entry = EntryEntity(index.toLong(), busyDay, time, "Entry $index", Instant.EPOCH, Instant.EPOCH)
            DayItem.EntryItem(entry, null)
        }

    /** November 2026 with the week starting on Monday. */
    private fun ui(
        selected: LocalDate,
        items: List<DayItem>,
    ): CalendarUi {
        val weeks =
            monthWeeks(YearMonth.of(2026, 11), DayOfWeek.MONDAY).map { week ->
                week.map { date -> date?.let { CalendarDay(it, 0) } }
            }
        return CalendarUi(
            period = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY),
            today = today,
            canGoNext = false,
            daysWritten = 1,
            daysCounted = 23,
            entryCount = items.size,
            body = CalendarBody.Month(weeks, selected, items),
            loaded = true,
        )
    }

    /** The default 640 dp is too short for the header, the grid and even an empty day's text, so it needs [height]. */
    private fun show(height: Dp = 800.dp) {
        rule.setContent {
            CompositionLocalProvider(LocalAnimationsEnabled provides { true }) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    Surface {
                        CalendarContent(
                            state = state,
                            pendingDeletions = emptyList(),
                            actions = CalendarActions(),
                            modifier = Modifier.size(360.dp, height),
                            firstDay = DayOfWeek.MONDAY,
                        )
                    }
                }
            }
        }
    }

    private fun canScrollForward(): Boolean {
        val range =
            rule
                .onNodeWithTag("calendarList")
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value() < range.maxValue()
    }

    /** Scrolls by touch (the grid slides away first), then to the day's end. */
    private fun scrollToEnd() {
        repeat(4) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }
        rule.onNodeWithTag("calendarList").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    }

    /** True when the grid is above the top edge: slid partly or wholly away. */
    private fun gridIsOffTheTop(): Boolean = gridTop() < 0f

    @Test
    fun anEmptyDayLeavesNothingToScrollToAndTheGridIsOnScreenAtFirst() {
        state = ui(emptyDay, emptyList())
        show()
        assertFalse("can scroll forward at the top", canScrollForward())
        rule.onNodeWithTag("calendarGrid").assertIsDisplayed()
        scrollToEnd()
        rule.waitForIdle()
        assertFalse("can scroll forward", canScrollForward())
        rule.onNodeWithTag("emptySelectedDay").assertIsDisplayed()
    }

    @Test
    fun aLongDayScrollsToItsLastRowPlusTheBottomPaddingAndNoFurther() {
        show()
        scrollToEnd()
        rule.waitForIdle()
        assertFalse(canScrollForward())
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot()
        val padding = Spacing.Md + BottomBarMetrics.BUTTON_PROTRUSION
        assertTrue("last ${last.bottom} list ${list.bottom}", last.bottom <= list.bottom - padding + 0.5.dp)
        // The row's own inner padding is the only slack allowed under its text.
        assertTrue("last ${last.bottom} list ${list.bottom}", list.bottom - last.bottom <= padding + 32.dp)
        // The content needs more than a screen, so the grid has scrolled off the top by only that much.
        assertTrue("the grid is scrolled off the top", gridIsOffTheTop())
    }

    @Test
    fun switchingFromALongDayScrolledToTheBottomToAnEmptyOneNeverLeavesABlankScreen() {
        show()
        scrollToEnd()
        rule.waitForIdle()
        assertTrue("the grid is scrolled off the top", gridIsOffTheTop())
        state = ui(emptyDay, emptyList())
        rule.waitForIdle()
        // The top part stays as collapsed as it was; the new day starts at its top.
        rule.onNodeWithTag("selectedDate").assertIsDisplayed()
        rule.onNodeWithTag("emptySelectedDay").assertIsDisplayed()
        assertFalse(canScrollForward())
    }

    private fun gridTop() =
        rule
            .onNodeWithTag("calendarGrid")
            .fetchSemanticsNode()
            .positionInRoot.y

    private fun dayScroll() =
        rule
            .onNodeWithTag("calendarList")
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()

    @Test
    fun scrollingTheDayCollapsesTheGridFirstAndScrollingBackRestoresItBeforeTheDayEnds() {
        show()
        val top = gridTop()
        repeat(4) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }
        rule.waitForIdle()
        assertTrue("the grid is away", gridIsOffTheTop())
        assertTrue("the day scrolled: ${dayScroll()}", dayScroll() > 0f)
        repeat(8) { rule.onNodeWithTag("calendarList").performTouchInput { swipeDown() } }
        rule.waitForIdle()
        assertEquals("the day is at its top", 0f, dayScroll(), 0.5f)
        assertEquals("the grid is back", top, gridTop(), 0.5f)
    }

    @Test
    fun aShortSlowDragOnTheDaySettlesBackAndAFlickCollapsesTheGridAllTheWay() {
        show()
        val top = gridTop()
        rule.onNodeWithTag("calendarList").performTouchInput { swipeUp(startY = centerY, endY = centerY - 60f) }
        rule.waitForIdle()
        assertEquals("the grid settles back", top, gridTop(), 0.5f)
        assertEquals("the day waited for the grid: ${dayScroll()}", 0f, dayScroll(), 0.5f)
        rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() }
        rule.waitForIdle()
        val gridHeight =
            rule
                .onNodeWithTag("calendarGrid")
                .fetchSemanticsNode()
                .size.height
        assertTrue("the grid is all the way away: ${gridTop()}", gridTop() <= -gridHeight.toFloat() + 0.5f)
    }

    @Test
    fun draggingTheGridCollapsesItAndDraggingTheDayDownBringsItBack() {
        show()
        val top = gridTop()
        rule.onNodeWithTag("calendarGrid").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue("the grid is away: ${gridTop()}", gridIsOffTheTop())
        rule.onNodeWithTag("selectedDate").assertIsDisplayed()
        repeat(4) { rule.onNodeWithTag("calendarList").performTouchInput { swipeDown() } }
        rule.waitForIdle()
        assertEquals("the grid is back", top, gridTop(), 0.5f)
    }

    @Test
    fun onAShortScreenTheDayKeepsRoomAndDraggingTheTopPartRevealsMore() {
        show(height = 300.dp)
        // Header, stats and grid are taller than the screen; the day still has its heading in reach.
        rule.onNodeWithTag("selectedDate").assertIsDisplayed()
        val before =
            rule
                .onNodeWithTag("selectedDate")
                .fetchSemanticsNode()
                .positionInRoot.y
        // A quick flick from the middle of the part of the grid that shows (it ends where the day starts), up to the
        // edge; derived from the grid's bounds, so another density or font scale moves it along.
        val grid = rule.onNodeWithTag("calendarGrid").fetchSemanticsNode().boundsInRoot
        val startY = (grid.top + (minOf(grid.bottom, before) - grid.top) / 2f).coerceAtLeast(1f)
        rule.onRoot().performTouchInput { swipeUp(startY = startY, endY = 0f) }
        rule.waitForIdle()
        rule.onNodeWithTag("selectedDate").assertIsDisplayed()
        val after =
            rule
                .onNodeWithTag("selectedDate")
                .fetchSemanticsNode()
                .positionInRoot.y
        assertTrue("the day moved up as the top part went: $after < $before", after < before)
        assertTrue("the day's heading is at the top of the screen: $after", after < 40f * rule.density.density)
    }
}
