package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.common.yearRows
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.navigation.AppLayout
import com.dayline.app.ui.navigation.LocalAppLayout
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
import kotlin.math.abs

/**
 * Calendar in a wide window (a phone on its side, 800 x 360): the title, the Week / Month / Year switch, the period
 * and the stacked stat cards in a fixed left pane, the period's body on the right. The layout is built from the
 * forced size, because the adaptive library reports the real window's height.
 */
class CalendarTwoPaneTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val busyDay = LocalDate.of(2026, 11, 10)
    private val landscape = DpSize(800.dp, 360.dp)
    private val portrait = DpSize(411.dp, 900.dp)

    private val entry =
        DayItem.EntryItem(
            EntryEntity(1, busyDay, LocalTime.of(8, 10), "Walked by the river", Instant.EPOCH, Instant.EPOCH),
            null,
        )

    private fun monthUi(): CalendarUi {
        val weeks =
            monthWeeks(YearMonth.of(2026, 11), DayOfWeek.MONDAY).map { week ->
                week.map { date -> date?.let { CalendarDay(it, if (it == busyDay) 1 else 0) } }
            }
        return CalendarUi(
            period = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY),
            today = today,
            canGoNext = true,
            daysWritten = 1,
            daysCounted = 23,
            entryCount = 1,
            body = CalendarBody.Month(weeks, busyDay, listOf(entry)),
        )
    }

    private fun weekUi(): CalendarUi {
        val period = Periods.containing(today, Granularity.WEEK, DayOfWeek.MONDAY)
        val days = (0..6).map { WeekDay(period.start.plusDays(it.toLong()), emptyList()) }
        return CalendarUi(period, today, false, 0, 1, 0, CalendarBody.Week(days))
    }

    private fun yearUi(): CalendarUi {
        val period = Periods.containing(today, Granularity.YEAR, DayOfWeek.MONDAY)
        return CalendarUi(
            period,
            today,
            false,
            1,
            327,
            1,
            CalendarBody.Year(yearRows(2026, DayOfWeek.MONDAY, today), mapOf(busyDay to 1)),
        )
    }

    private var state by mutableStateOf(monthUi())
    private val selects = mutableListOf<LocalDate>()
    private val shown = mutableListOf<LocalDate>()
    private val steps = mutableListOf<String>()
    private val granularities = mutableListOf<Granularity>()
    private var forcedDensity = 1f

    private fun show(size: DpSize = landscape) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    // A forced size scales the density, so pixels are converted with the density the screen sees.
                    forcedDensity = LocalDensity.current.density
                    val layout = AppLayout(WindowSizeClass(size.width.value.toInt(), size.height.value.toInt()))
                    CompositionLocalProvider(LocalAppLayout provides layout) {
                        CalendarContent(
                            state = state,
                            pendingDeletions = emptyList(),
                            actions =
                                CalendarActions(
                                    onPrevious = { steps += "previous" },
                                    onNext = { steps += "next" },
                                    onGranularity = { granularities += it },
                                    onSelect = { selects += it },
                                    onShowDay = { shown += it },
                                ),
                            modifier = Modifier.size(size),
                            firstDay = DayOfWeek.MONDAY,
                        )
                    }
                }
            }
        }
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    @Test
    fun theHeaderAndStatsAreInTheLeftPaneAndTheMonthGridFillsTheRight() {
        show()
        rule.onNodeWithTag("sidePane").assertIsDisplayed()
        rule.onNodeWithTag("calendarGrid").assertIsDisplayed()
        val side = bounds("sidePane")
        val grid = bounds("calendarGrid")
        val density = forcedDensity
        assertTrue("the side pane is on the left: $side, $grid", side.right <= grid.left + 1f)
        assertTrue("side pane at most 320 dp wide: $side", side.width <= 320f * density + 1f)
        assertTrue("the grid gets the rest: $grid", grid.width >= 300f * density)
        listOf("tabTitle", "granularity_MONTH", "periodLabel", "periodPrevious", "stat_first", "stat_second").forEach {
            val node = bounds(it)
            assertTrue("$it inside the side pane: $node in $side", node.left >= side.left && node.right <= side.right)
        }
        val first = bounds("stat_first")
        val second = bounds("stat_second")
        assertTrue("the stat cards are stacked: $first, $second", first.bottom <= second.top + 1f)
        assertTrue("the cards share the width", abs(first.width - second.width) < 2f)
    }

    @Test
    fun theWholeMonthGridIsVisibleWithoutScrolling() {
        show()
        val grid = bounds("calendarGrid")
        val screen = 360f * forcedDensity
        assertTrue("the grid starts on screen: $grid", grid.top >= 0f)
        assertTrue("the grid ends on screen: $grid", grid.bottom <= screen + 1f)
        rule.onNodeWithTag("calendarDay_${LocalDate.of(2026, 11, 30)}").assertIsDisplayed()
        rule.onNodeWithTag("calendarDay_${LocalDate.of(2026, 11, 1)}").assertIsDisplayed()
    }

    @Test
    fun theChosenDaysEntriesAreBelowTheGridInTheRightPane() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("selectedDate"))
        rule.onNodeWithTag("selectedDate").assertIsDisplayed()
        val text = bounds(rule.onNodeWithText("Walked by the river"))
        assertTrue("the entry is on screen: $text, list ${bounds("calendarList")}", text.bottom <= 360f * forcedDensity)
        val side = bounds("sidePane")
        assertTrue("the entries are right of the side pane", bounds("selectedDate").left >= side.right - 1f)
    }

    @Test
    fun theLeftPaneStaysPutWhileTheRightPaneScrolls() {
        show()
        val before = bounds("periodLabel")
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("selectedDate"))
        rule.waitForIdle()
        assertEquals(before, bounds("periodLabel"))
    }

    @Test
    fun switchingPagingAndSelectingStillWork() {
        show()
        rule.onNodeWithTag("granularity_WEEK").performClick()
        rule.onNodeWithTag("granularity_YEAR").performClick()
        rule.onNodeWithContentDescription("Previous period").performClick()
        rule.onNodeWithContentDescription("Next period").performClick()
        rule.onNodeWithTag("calendarDay_${LocalDate.of(2026, 11, 12)}").performClick()
        assertEquals(listOf(Granularity.WEEK, Granularity.YEAR), granularities)
        assertEquals(listOf("previous", "next"), steps)
        assertEquals(listOf(LocalDate.of(2026, 11, 12)), selects)
    }

    @Test
    fun theTodayButtonIsInTheLeftPaneAndJumpsToToday() {
        show()
        rule.onNodeWithTag("periodToday").assertIsDisplayed()
        val side = bounds("sidePane")
        val button = bounds("periodToday")
        assertTrue(
            "Today inside the side pane: $button in $side",
            button.left >= side.left && button.right <= side.right,
        )
        assertTrue("Today is before the arrows: $button", button.right <= bounds("periodPrevious").left + 1f)
        rule.onNodeWithTag("periodToday").performClick()
        assertEquals(listOf(today), shown)
    }

    @Test
    fun theChosenDayInTheRightPaneSwipesToTheNextDay() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("selectedDate"))
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(listOf(busyDay.plusDays(1)), shown)
        // The side pane stays where it was.
        assertTrue(bounds("periodLabel").right <= bounds("selectedDayBlock").left + 1f)
    }

    @Test
    fun theWeekAndTheYearShowInTheRightPane() {
        state = weekUi()
        show()
        val side = bounds("sidePane")
        rule.onNodeWithTag("calendarWeek").assertIsDisplayed()
        assertTrue("the week is right of the side pane", bounds("calendarWeek").left >= side.right - 1f)
        state = yearUi()
        rule.waitForIdle()
        rule.onNodeWithTag("calendarYear").assertIsDisplayed()
        assertTrue("the year is right of the side pane", bounds("calendarYear").left >= side.right - 1f)
        rule.onNodeWithTag("granularity_YEAR").assertIsDisplayed()
    }

    @Test
    fun aPortraitPhoneHasNoSidePaneAndTheStatsSitSideBySide() {
        show(portrait)
        rule.onAllNodesWithTag("sidePane").assertCountEquals(0)
        val first = bounds("stat_first")
        val second = bounds("stat_second")
        assertTrue("the stat cards are side by side", first.right <= second.left + 1f)
        assertTrue("same row", abs(first.top - second.top) < 2f)
        assertTrue("the title is above the grid", bounds("tabTitle").bottom <= bounds("calendarGrid").top)
    }
}
