package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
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

class CalendarScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val november = YearMonth.of(2026, 11)
    private val busyDay = LocalDate.of(2026, 11, 10)
    private val emptyDay = LocalDate.of(2026, 11, 12)
    private val moodOnlyDay = LocalDate.of(2026, 11, 14)

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, busyDay, time, text, Instant.EPOCH, Instant.EPOCH), null)

    private fun overview(date: LocalDate) =
        when (date) {
            busyDay -> DayOverview(date, 2, 4, isExplicit = false)
            moodOnlyDay -> DayOverview(date, 0, 2, isExplicit = false)
            else -> DayOverview(date, 0, null, isExplicit = false)
        }

    /** November 2026 with the week starting on Monday; the 1st is a Sunday. */
    private fun ui(
        month: YearMonth = november,
        selected: LocalDate? = busyDay,
        items: List<DayItem> = listOf(entry(1, "Walked by the river")),
        loaded: Boolean = true,
    ): CalendarUi {
        val lead = (month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { overview(month.atDay(it)) }
        val padded = cells + List((7 - cells.size % 7) % 7) { null }
        return CalendarUi(month, padded.chunked(7), selected, items, today, loaded)
    }

    private var state by mutableStateOf(ui())
    private val selects = mutableListOf<LocalDate>()
    private val openedDays = mutableListOf<LocalDate>()
    private val newEntries = mutableListOf<LocalDate>()
    private val openedEntries = mutableListOf<Long>()
    private val months = mutableListOf<YearMonth>()

    @Composable
    private fun Calendar(modifier: Modifier = Modifier) {
        CalendarContent(
            state = state,
            pendingDeletions = emptyList(),
            actions =
                CalendarActions(
                    onMonthChange = { months += it },
                    onSelect = { selects += it },
                    onOpenDay = { openedDays += it },
                    onNewEntry = { newEntries += it },
                    onUndoDelete = {},
                    onDismissDelete = {},
                    timeline = TimelineActions(onOpenEntry = { openedEntries += it }),
                ),
            modifier = modifier,
        )
    }

    private fun show(
        width: Dp = 360.dp,
        height: Dp = 640.dp,
        fontScale: Float = 1f,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    Surface { Calendar(Modifier.size(width, height)) }
                }
            }
        }
    }

    private fun day(date: LocalDate) = rule.onNodeWithTag("calendarDay_$date")

    private fun pips(date: LocalDate) =
        rule.onAllNodes(hasTestTag("pip") and hasAnyAncestor(hasTestTag("calendarDay_$date")), useUnmergedTree = true)

    private fun description(date: LocalDate): String =
        day(date).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    @Test
    fun showsTheLocalizedMonthAndEveryDateOfIt() {
        show()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        (1..30).forEach { rule.onNodeWithTag("calendarDay_${november.atDay(it)}").assertExists() }
        rule.onNodeWithTag("calendarDay_2026-12-01").assertDoesNotExist()
    }

    @Test
    fun aDayWithTwoEntriesShowsTwoPipsAndItsMood() {
        show()
        pips(busyDay).assertCountEquals(2)
        // The emoji is hidden from TalkBack like the week strip's; the day's description names the mood instead.
        assertTrue(description(busyDay), description(busyDay).contains("Good mood"))
        assertTrue(description(busyDay), description(busyDay).contains("2 entries"))
    }

    @Test
    fun aDayWithNothingShowsOneFaintPipAndNoMood() {
        show()
        pips(emptyDay).assertCountEquals(1)
        assertTrue(description(emptyDay).contains("no mood"))
    }

    @Test
    fun tappingAnEmptyDayOpensTheEditorForThatDate() {
        show()
        day(emptyDay).performClick()
        assertEquals(listOf(emptyDay), newEntries)
        assertEquals(listOf(emptyDay), selects)
        assertTrue(openedDays.isEmpty())
    }

    @Test
    fun tappingADayWithEntriesOpensTheDayScreen() {
        show()
        day(busyDay).performClick()
        assertEquals(listOf(busyDay), openedDays)
        assertEquals(listOf(busyDay), selects)
        assertTrue(newEntries.isEmpty())
    }

    @Test
    fun tappingADayWithOnlyAMoodOpensTheDayScreen() {
        show()
        day(moodOnlyDay).performClick()
        assertEquals(listOf(moodOnlyDay), openedDays)
        assertTrue(newEntries.isEmpty())
    }

    @Test
    fun futureDaysAreDisabledAndOpenNothing() {
        show()
        val future = today.plusDays(1)
        day(future).assertIsNotEnabled()
        day(today).assertIsEnabled()
        day(future).performClick()
        assertTrue(selects.isEmpty() && newEntries.isEmpty() && openedDays.isEmpty())
    }

    @Test
    fun todayIsMarked() {
        show()
        assertTrue(description(today).startsWith("Today"))
        assertFalse(description(today.minusDays(1)).startsWith("Today"))
    }

    @Test
    fun theMonthButtonsReportThePreviousAndNextMonth() {
        state = ui(month = YearMonth.of(2026, 10), selected = null, items = emptyList())
        show()
        rule.onNodeWithContentDescription("Previous month").performClick()
        rule.onNodeWithContentDescription("Next month").performClick()
        assertEquals(listOf(YearMonth.of(2026, 9), november), months)
    }

    @Test
    fun youCannotPageBeyondTheCurrentMonth() {
        show()
        rule.onNodeWithContentDescription("Next month").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Previous month").assertIsEnabled()
    }

    @Test
    fun theSelectedDaysTimelineShowsBelowTheGridWithNoNowNode() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasText("Walked by the river"))
        rule.onNodeWithText("Walked by the river").assertIsDisplayed()
        rule.onAllNodesWithTag("nowNode").assertCountEquals(0)
        rule.onAllNodesWithTag("timelineEntry").assertCountEquals(1)
    }

    @Test
    fun tappingAnEntryInTheTimelineOpensIt() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasText("Walked by the river"))
        rule.onNodeWithText("Walked by the river").performClick()
        assertEquals(listOf(1L), openedEntries)
    }

    @Test
    fun aSelectedDayWithNothingSaysSo() {
        state = ui(selected = emptyDay, items = emptyList())
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("emptySelectedDay"))
        rule.onNodeWithTag("emptySelectedDay").assertIsDisplayed()
    }

    @Test
    fun nothingShowsBeforeTheMonthHasLoadedButTheTitleDoes() {
        state = ui(loaded = false)
        show()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        rule.onAllNodesWithTag("emptySelectedDay").assertCountEquals(0)
        rule.onAllNodesWithTag("timelineEntry").assertCountEquals(0)
    }

    @Test
    fun theLastContentClearsThePlusButton() {
        state = ui(items = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) })
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasText("Entry 12"))
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last ${last.bottom} list ${list.bottom}", last.bottom <= clear)
    }

    @Test
    fun cellsAreAtLeast48dpAtFontScale2AndNothingOverflowsAt320dp() {
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        listOf(busyDay, emptyDay, today).forEach {
            day(it).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        // The grid scrolls sideways when seven 48dp cells do not fit, so the page itself never does.
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        assertTrue(list.left >= 0.dp && list.right <= 320.dp)
        rule.onNodeWithText("November 2026").assertIsDisplayed()
    }

    @Test
    fun theSelectedDayIsMarkedAsSelected() {
        show()
        day(busyDay).assertIsSelected()
        day(emptyDay).assertIsNotSelected()
    }
}
