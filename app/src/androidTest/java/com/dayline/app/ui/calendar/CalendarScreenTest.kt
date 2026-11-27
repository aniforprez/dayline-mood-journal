package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPaletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    private val monthSteps = mutableListOf<String>()
    private val deleted = mutableListOf<DayItem>()

    @Composable
    private fun Calendar(modifier: Modifier = Modifier) {
        CalendarContent(
            state = state,
            pendingDeletions = emptyList(),
            actions =
                CalendarActions(
                    onPreviousMonth = { monthSteps += "previous" },
                    onNextMonth = { monthSteps += "next" },
                    onSelect = { selects += it },
                    onOpenDay = { openedDays += it },
                    onNewEntry = { newEntries += it },
                    onUndoDelete = {},
                    onDismissDelete = {},
                    timeline = TimelineActions(onOpenEntry = { openedEntries += it }, onDelete = { deleted += it }),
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

    private fun clickLabel(date: LocalDate): String? =
        day(date).fetchSemanticsNode().config[SemanticsActions.OnClick].label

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
    fun theMergedCellHasNoTextAndExactlyItsDescription() {
        show()
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
        val config = day(busyDay).fetchSemanticsNode().config
        // The number and the emoji must not leak into the cell's node: a screen reader says the description only.
        assertNull(config.getOrNull(SemanticsProperties.Text))
        assertEquals(
            listOf("${format.format(busyDay)}, Good mood, 2 entries"),
            config[SemanticsProperties.ContentDescription],
        )
    }

    @Test
    fun aDayWithNothingShowsNoPipsAndNoMood() {
        show()
        pips(emptyDay).assertCountEquals(0)
        assertTrue(description(emptyDay).contains("no mood"))
    }

    @Test
    fun aFirstTapSelectsTheDayAndOpensNothing() {
        show()
        day(emptyDay).performClick()
        assertEquals(listOf(emptyDay), selects)
        day(moodOnlyDay).performClick()
        assertEquals(listOf(emptyDay, moodOnlyDay), selects)
        assertTrue(openedDays.isEmpty() && newEntries.isEmpty())
    }

    @Test
    fun tappingTheSelectedDayWithEntriesOpensTheDayScreen() {
        show()
        day(busyDay).performClick()
        assertEquals(listOf(busyDay), openedDays)
        assertTrue(selects.isEmpty() && newEntries.isEmpty())
    }

    @Test
    fun tappingTheSelectedEmptyDayOpensTheEditorForThatDate() {
        state = ui(selected = emptyDay, items = emptyList())
        show()
        day(emptyDay).performClick()
        assertEquals(listOf(emptyDay), newEntries)
        assertTrue(selects.isEmpty() && openedDays.isEmpty())
    }

    @Test
    fun tappingTheSelectedDayWithOnlyAMoodOpensTheDayScreen() {
        state = ui(selected = moodOnlyDay, items = emptyList())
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
    fun theMonthButtonsReportPreviousAndNext() {
        state = ui(month = YearMonth.of(2026, 10), selected = null, items = emptyList())
        show()
        rule.onNodeWithContentDescription("Previous month").performClick()
        rule.onNodeWithContentDescription("Next month").performClick()
        assertEquals(listOf("previous", "next"), monthSteps)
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
        val items = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        state = ui(items = items)
        show()
        // The month header, the grid and the day's heading come first, then one row per entry: scroll to the end.
        val lastIndex = 3 + items.size - 1
        rule.onNodeWithTag("calendarList").performScrollToIndex(lastIndex)
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last ${last.bottom} list ${list.bottom}", last.bottom <= clear)
    }

    @Test
    fun allSevenColumnsFitAt320dpAndFontScale2() {
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        // Monday first: the 1st (a Sunday) is in the seventh column, the 2nd in the first.
        val first = day(november.atDay(2)).getUnclippedBoundsInRoot()
        val seventh = day(november.atDay(1)).getUnclippedBoundsInRoot()
        assertTrue("first column starts at ${first.left}", first.left >= 0.dp)
        assertTrue("seventh column ends at ${seventh.right}", seventh.right <= 320.dp)
        assertTrue("seventh column is right of the first", seventh.left > first.right)
        // Cells share the width: about 45dp each, and at least 48dp tall.
        listOf(busyDay, emptyDay, today).forEach { day(it).assertHeightIsAtLeast(48.dp) }
        assertTrue("cell is ${seventh.width}", seventh.width >= 40.dp)
        rule.onNodeWithText("November 2026").assertIsDisplayed()
    }

    @Test
    fun cellsAreAtLeast48dpTallAtNormalSize() {
        show()
        listOf(busyDay, emptyDay, today).forEach { day(it).assertHeightIsAtLeast(48.dp) }
    }

    @Test
    fun longPressingATimelineEntryOffersDeleteAndItReachesTheCallback() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasText("Walked by the river"))
        rule.onNodeWithText("Walked by the river").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("e1"), deleted.map { it.key })
        assertTrue(openedEntries.isEmpty())
    }

    @Test
    fun clickLabelsSaySelectOpenDayOrWriteEntry() {
        show()
        assertEquals("Select", clickLabel(emptyDay))
        assertEquals("Open day", clickLabel(busyDay))
        state = ui(selected = emptyDay, items = emptyList())
        rule.waitForIdle()
        assertEquals("Write entry", clickLabel(emptyDay))
        assertEquals("Select", clickLabel(busyDay))
    }

    @Test
    fun theSelectedDaysTimelineShowsNoMoodColours() {
        val items =
            listOf(
                DayItem.MoodCheckinItem(2, 4, LocalTime.of(7, 0), null),
                DayItem.EntryItem(entry(1, "Walked", LocalTime.of(8, 0)).entry, 5),
            )
        state = ui(items = items)
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("entryCard"))
        val palette = moodPaletteFor(dark = false)
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        val nodes = rule.onAllNodes(hasTestTag("timelineNode"), useUnmergedTree = true)
        val disc = nodes[0].getUnclippedBoundsInRoot()
        val dot = nodes[1].getUnclippedBoundsInRoot()

        fun at(
            x: Float,
            y: Float,
        ) = image[(x * density).toInt(), (y * density).toInt()]

        // The disc is read 1.5dp inside its left edge, where a soft disc would show its colour.
        fun isMood(color: Color) =
            (1..5).any { level ->
                listOf(palette.of(level).soft, palette.of(level).strong).any {
                    abs(it.red - color.red) + abs(it.green - color.green) + abs(it.blue - color.blue) < 0.06f
                }
            }
        val discMiddle = (disc.top.value + disc.bottom.value) / 2
        assertFalse("check-in node is tinted", isMood(at(disc.left.value + 1.5f, discMiddle)))
        val dotMiddle = (dot.top.value + dot.bottom.value) / 2
        assertFalse("entry dot is mood coloured", isMood(at((dot.left.value + dot.right.value) / 2, dotMiddle)))
        val card = rule.onNodeWithTag("entryCard").getUnclippedBoundsInRoot()
        assertFalse("entry card is tinted", isMood(at(card.left.value + 20f, card.top.value + 3f)))
    }

    @Test
    fun theSelectedDayIsMarkedAsSelected() {
        show()
        day(busyDay).assertIsSelected()
        day(emptyDay).assertIsNotSelected()
    }
}
