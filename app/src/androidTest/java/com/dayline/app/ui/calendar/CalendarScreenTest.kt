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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.common.yearRows
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalBottomBarPadding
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
    private val checkinOnlyDay = LocalDate.of(2026, 11, 14)

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, busyDay, time, text, Instant.EPOCH, Instant.EPOCH), null)

    private fun count(date: LocalDate) = if (date == busyDay) 2 else 0

    /** November 2026 with the week starting on Monday; the 1st is a Sunday. */
    private fun ui(
        selected: LocalDate? = busyDay,
        items: List<DayItem> = listOf(entry(1, "Walked by the river")),
        loaded: Boolean = true,
        canGoNext: Boolean = false,
    ): CalendarUi {
        val weeks =
            monthWeeks(november, DayOfWeek.MONDAY).map { week ->
                week.map { date -> date?.let { CalendarDay(it, count(it)) } }
            }
        return CalendarUi(
            period = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY),
            today = today,
            canGoNext = canGoNext,
            daysWritten = 1,
            daysCounted = 23,
            entryCount = 2,
            body = CalendarBody.Month(weeks, selected, items),
            loaded = loaded,
        )
    }

    private fun weekUi(): CalendarUi {
        val period = Periods.containing(today, Granularity.WEEK, DayOfWeek.MONDAY)
        val days =
            (0..6).map { offset ->
                val date = period.start.plusDays(offset.toLong())
                val entries =
                    if (offset == 0) {
                        listOf(
                            WeekEntry(1, LocalTime.of(9, 5), "Coffee and a quiet start."),
                            WeekEntry(2, LocalTime.of(13, 0), "Lunch with the team."),
                        )
                    } else {
                        emptyList()
                    }
                WeekDay(date, entries)
            }
        return CalendarUi(period, today, false, 1, 1, 2, CalendarBody.Week(days))
    }

    private fun yearUi(): CalendarUi {
        val period = Periods.containing(today, Granularity.YEAR, DayOfWeek.MONDAY)
        val counts =
            mapOf(
                LocalDate.of(2026, 3, 1) to 1,
                LocalDate.of(2026, 3, 2) to 2,
                LocalDate.of(2026, 3, 3) to 3,
                LocalDate.of(2026, 3, 4) to 7,
            )
        val rows = yearRows(2026, DayOfWeek.MONDAY, today)
        return CalendarUi(period, today, false, 4, 327, 13, CalendarBody.Year(rows, counts))
    }

    private var state by mutableStateOf(ui())
    private val selects = mutableListOf<LocalDate>()
    private val openedDays = mutableListOf<LocalDate>()
    private val newEntries = mutableListOf<LocalDate>()
    private val openedEntries = mutableListOf<Long>()
    private val steps = mutableListOf<String>()
    private val granularities = mutableListOf<Granularity>()
    private val deleted = mutableListOf<DayItem>()
    private var barPadding = 0.dp
    private var animations = true
    private var pending by mutableStateOf(emptyList<DeletedItem>())

    @Composable
    private fun Calendar(modifier: Modifier = Modifier) {
        CalendarContent(
            state = state,
            pendingDeletions = pending,
            actions =
                CalendarActions(
                    onPrevious = { steps += "previous" },
                    onNext = { steps += "next" },
                    onGranularity = { granularities += it },
                    onSelect = { selects += it },
                    onOpenDay = { openedDays += it },
                    onNewEntry = { newEntries += it },
                    onUndoDelete = {},
                    onDismissDelete = {},
                    timeline = TimelineActions(onOpenEntry = { openedEntries += it }, onDelete = { deleted += it }),
                ),
            modifier = modifier,
            firstDay = DayOfWeek.MONDAY,
        )
    }

    private fun show(
        width: Dp = 360.dp,
        height: Dp = 640.dp,
        fontScale: Float = 1f,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalBottomBarPadding provides barPadding,
                LocalAnimationsEnabled provides { animations },
            ) {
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
    fun theHeaderIsTheTitleThenTheSwitchThenThePeriodWithArrows() {
        show()
        val title = rule.onNodeWithTag("tabTitle").assertIsDisplayed().getUnclippedBoundsInRoot()
        val switch = rule.onNodeWithTag("granularity_MONTH").getUnclippedBoundsInRoot()
        val label = rule.onNodeWithTag("periodLabel").getUnclippedBoundsInRoot()
        rule.onNodeWithText("Calendar").assertIsDisplayed()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        assertTrue(title.bottom <= switch.top && switch.bottom <= label.top)
        val previous = rule.onNodeWithContentDescription("Previous period").getUnclippedBoundsInRoot()
        val next = rule.onNodeWithContentDescription("Next period").getUnclippedBoundsInRoot()
        assertTrue(label.right <= previous.left + 1.dp && previous.right <= next.left + 1.dp)
        rule.onNodeWithTag("granularity_MONTH").assertIsSelected()
    }

    @Test
    fun theStatsAreDaysWrittenOfTheDaysSoFarAndTheEntryCount() {
        show()
        rule.onNodeWithText("1 of 23").assertIsDisplayed()
        rule.onNodeWithText("days written").assertIsDisplayed()
        rule.onNodeWithText("2").assertIsDisplayed()
        rule.onNodeWithText("entries").assertIsDisplayed()
    }

    @Test
    fun theSwitchReportsTheChosenGranularity() {
        show()
        rule.onNodeWithTag("granularity_WEEK").performClick()
        rule.onNodeWithTag("granularity_YEAR").performClick()
        assertEquals(listOf(Granularity.WEEK, Granularity.YEAR), granularities)
    }

    @Test
    fun youCannotPageBeyondThePeriodHoldingTodayAndBothArrowsReport() {
        show()
        rule.onNodeWithContentDescription("Next period").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Previous period").assertIsEnabled().performClick()
        state = ui(canGoNext = true, selected = null, items = emptyList())
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Next period").assertIsEnabled().performClick()
        assertEquals(listOf("previous", "next"), steps)
    }

    @Test
    fun showsEveryDateOfTheMonth() {
        show()
        (1..30).forEach { rule.onNodeWithTag("calendarDay_${november.atDay(it)}").assertExists() }
        rule.onNodeWithTag("calendarDay_2026-12-01").assertDoesNotExist()
    }

    @Test
    fun aDayWithTwoEntriesShowsTwoPipsAndNoMoodAnywhere() {
        show()
        pips(busyDay).assertCountEquals(2)
        pips(emptyDay).assertCountEquals(0)
        assertTrue(description(busyDay), description(busyDay).contains("2 entries"))
        assertFalse(description(busyDay), description(busyDay).contains("mood"))
        // No mood face either: a face's name is its mood's name.
        listOf("Very low", "Low", "Okay", "Good", "Great").forEach {
            rule.onAllNodesWithContentDescription(it, useUnmergedTree = true).assertCountEquals(0)
        }
        rule.assertNoEmoji()
    }

    @Test
    fun theMergedCellHasNoTextAndExactlyItsDescription() {
        show()
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
        val config = day(busyDay).fetchSemanticsNode().config
        // The number must not leak into the cell's node: a screen reader says the description only.
        assertNull(config.getOrNull(SemanticsProperties.Text))
        assertEquals(listOf("${format.format(busyDay)}, 2 entries"), config[SemanticsProperties.ContentDescription])
    }

    @Test
    fun aFirstTapSelectsTheDayAndOpensNothing() {
        show()
        day(emptyDay).performClick()
        assertEquals(listOf(emptyDay), selects)
        day(checkinOnlyDay).performClick()
        assertEquals(listOf(emptyDay, checkinOnlyDay), selects)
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
    fun tappingTheSelectedDayWithOnlyACheckinOpensTheDayScreen() {
        state = ui(selected = checkinOnlyDay, items = listOf(DayItem.MoodCheckinItem(1, 2, LocalTime.of(9, 0), null)))
        show()
        day(checkinOnlyDay).performClick()
        assertEquals(listOf(checkinOnlyDay), openedDays)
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
    fun theSelectedDaysTimelineShowsBelowTheGridWithNoNowNode() {
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasText("Walked by the river"))
        rule.onNodeWithText("Walked by the river").assertIsDisplayed()
        rule.onAllNodesWithTag("nowNode").assertCountEquals(0)
        rule.onAllNodesWithTag("timelineEntry").assertCountEquals(1)
    }

    @Test
    fun theTimelineShowsCheckinsAsNeutralRowsWithoutMoodColoursOrFaces() {
        val items =
            listOf(
                DayItem.MoodCheckinItem(2, 4, LocalTime.of(7, 0), null),
                DayItem.EntryItem(entry(1, "Walked", LocalTime.of(8, 0)).entry, 5),
            )
        state = ui(items = items)
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("entryCard"))
        rule.onAllNodesWithTag("timelineCheckin").assertCountEquals(1)
        // The entry's linked mood shows no face on the Calendar.
        rule.onAllNodesWithTag("entryMood", useUnmergedTree = true).assertCountEquals(0)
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

        // The node is read at its left edge, where a soft backdrop would show its colour (the face's own disc,
        // drawn inside the node, starts a little further in).
        fun isMood(color: Color) =
            (1..5).any { level ->
                listOf(palette.of(level).soft, palette.of(level).strong).any {
                    abs(it.red - color.red) + abs(it.green - color.green) + abs(it.blue - color.blue) < 0.06f
                }
            }
        val discMiddle = (disc.top.value + disc.bottom.value) / 2
        assertFalse("check-in node is tinted", isMood(at(disc.left.value + 0.5f, discMiddle)))
        val dotMiddle = (dot.top.value + dot.bottom.value) / 2
        assertFalse("entry dot is mood coloured", isMood(at((dot.left.value + dot.right.value) / 2, dotMiddle)))
        val card = rule.onNodeWithTag("entryCard").getUnclippedBoundsInRoot()
        assertFalse("entry card is tinted", isMood(at(card.left.value + 20f, card.top.value + 3f)))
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
    fun nothingShowsBeforeThePeriodHasLoadedButTheTitleDoes() {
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
        scrollToEnd()
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last ${last.bottom} list ${list.bottom}", last.bottom <= clear)
    }

    @Test
    fun theLastContentClearsTheBarAndTheButtonWhenTheContentDrawsUnderThem() {
        barPadding = 80.dp
        val items = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        state = ui(items = items)
        show()
        scrollToEnd()
        val list = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot()
        val clear = list.bottom - 80.dp - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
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

    private fun scrollBy(amount: Dp) {
        val px = with(rule.density) { amount.toPx() }
        rule.onNodeWithTag("calendarList").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, px) }
    }

    private fun scrollToEnd() =
        rule.onNodeWithTag("calendarList").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }

    private fun gridTop() = rule.onNodeWithTag("calendarGrid").getUnclippedBoundsInRoot().top

    private val headingFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())

    private fun headingLeft(date: LocalDate) =
        rule
            .onNode(hasTestTag("selectedDate") and hasText(headingFormat.format(date)))
            .getUnclippedBoundsInRoot()
            .left

    @Test
    fun switchingFromALongDayToAnEmptyOneKeepsTheScroll() {
        val items = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        state = ui(items = items)
        show()
        // Scrolled so the grid is partly off the top, with the day still tappable.
        scrollBy(gridTop() + 40.dp)
        val before = gridTop()
        assertTrue("grid top $before", before < 0.dp)
        day(emptyDay).assertIsDisplayed().performClick()
        assertEquals(listOf(emptyDay), selects)
        state = ui(selected = emptyDay, items = emptyList())
        rule.waitForIdle()
        assertEquals(before.value, gridTop().value, 0.5f)
        rule.onNodeWithTag("emptySelectedDay").assertIsDisplayed()
    }

    /**
     * Selects [from], scrolls its block to the top, then selects [to] with the clock stepped by hand. Returns the
     * heading's x before the change and [to]'s heading x on each frame until the change is over.
     */
    private fun headingXsWhileSelecting(
        from: LocalDate,
        to: LocalDate,
        onFirstFrame: () -> Unit = {},
    ): Pair<Dp, List<Dp>> {
        state = ui(selected = from, items = emptyList())
        show()
        // The header, the stats and the grid come first, then the selected day's block.
        rule.onNodeWithTag("calendarList").performScrollToIndex(3)
        val before = headingLeft(from)
        rule.mainClock.autoAdvance = false
        state = ui(selected = to, items = emptyList())
        val seen = mutableListOf<Dp>()
        rule.mainClock.advanceTimeByFrame()
        seen += headingLeft(to)
        onFirstFrame()
        repeat((Motion.PAGE_MILLIS * 2 / FRAME_MILLIS).toInt()) {
            rule.mainClock.advanceTimeBy(FRAME_MILLIS)
            seen += headingLeft(to)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return before to seen
    }

    @Test
    fun aDayChangeFadesInPlaceAndTheNewDayIsShownAtTheEnd() {
        val (before, seen) = headingXsWhileSelecting(busyDay, emptyDay)
        seen.forEach { assertEquals("the heading never moves sideways", before.value, it.value, 0.5f) }
        rule.onNode(hasTestTag("selectedDate") and hasText(headingFormat.format(busyDay))).assertDoesNotExist()
        rule.onNodeWithTag("emptySelectedDay").assertIsDisplayed()
        assertEquals(before.value, headingLeft(emptyDay).value, 0.5f)
    }

    @Test
    fun anEarlierDayFadesInPlaceToo() {
        val (before, seen) = headingXsWhileSelecting(emptyDay, busyDay)
        seen.forEach { assertEquals("the heading never moves sideways", before.value, it.value, 0.5f) }
        rule.onNode(hasTestTag("selectedDate") and hasText(headingFormat.format(emptyDay))).assertDoesNotExist()
        assertEquals(before.value, headingLeft(busyDay).value, 0.5f)
    }

    @Test
    fun withAnimationsOffTheNewDayIsInPlaceOnTheFirstFrame() {
        animations = false
        val (before, seen) =
            headingXsWhileSelecting(busyDay, emptyDay) {
                // The old day is already gone: nothing overlaps.
                rule.onNode(hasTestTag("selectedDate") and hasText(headingFormat.format(busyDay))).assertDoesNotExist()
            }
        assertEquals(before.value, seen.first().value, 0.5f)
    }

    @Test
    fun aSnackbarFloatsOverTheListWithoutResizingOrScrollingIt() {
        val items = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        state = ui(items = items)
        show()
        scrollToEnd()
        rule.waitForIdle()
        val height = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot().height
        val scrolled =
            rule
                .onNodeWithTag("calendarList")
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
        assertTrue("scrolled to the end: $scrolled", scrolled > 0f)

        pending = listOf(DeletedItem.Checkin(MoodCheckinEntity(1, busyDay, LocalTime.of(7, 0), 3)))
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()
        rule.waitForIdle()

        val heightAfter = rule.onNodeWithTag("calendarList").getUnclippedBoundsInRoot().height
        assertEquals(height.value, heightAfter.value, 0.5f)
        val after =
            rule
                .onNodeWithTag("calendarList")
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
        assertEquals(scrolled, after, 0.5f)
    }

    @Test
    fun aDeletedRowShrinksAwayAndAnUndoneOneGrowsBack() {
        val both = listOf(entry(1, "First", LocalTime.of(8, 0)), entry(2, "Second", LocalTime.of(9, 0)))
        state = ui(items = both)
        show()
        rule.onNodeWithTag("calendarList").performScrollToIndex(3)
        val full = rule.onNodeWithText("Second").getUnclippedBoundsInRoot().height
        rule.mainClock.autoAdvance = false
        state = ui(items = both.take(1))
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.ITEM_MILLIS / 2L)
        // Halfway through, the deleted row is still there, on its way out.
        rule.onNodeWithText("Second").assertExists()
        rule.mainClock.advanceTimeBy(Motion.ITEM_MILLIS * 2L)
        rule.onNodeWithText("Second").assertDoesNotExist()
        // Undo: it comes back, growing in.
        state = ui(items = both)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.ITEM_MILLIS / 2L)
        rule.onAllNodesWithTag("timelineEntry").assertCountEquals(2)
        rule.mainClock.advanceTimeBy(Motion.ITEM_MILLIS * 2L)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val back = rule.onNodeWithText("Second").getUnclippedBoundsInRoot()
        assertEquals(full.value, back.height.value, 0.5f)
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
    fun theSelectedDayIsMarkedAsSelected() {
        show()
        day(busyDay).assertIsSelected()
        day(emptyDay).assertIsNotSelected()
    }

    @Test
    fun theWeekListsTheSevenDaysWithEntryTimesAndFirstLines() {
        state = weekUi()
        show()
        rule.onNodeWithTag("granularity_MONTH").assertIsNotSelected()
        rule.onNodeWithText("1 of 1").assertIsDisplayed()
        (23..29).forEach { rule.onNodeWithTag("weekDay_2026-11-$it").assertExists() }
        rule.onNodeWithText("Coffee and a quiet start.").assertIsDisplayed()
        rule.onNodeWithText("Lunch with the team.").assertIsDisplayed()
        rule.onNodeWithText("9:05", substring = true).assertIsDisplayed()
        // A day with nothing past says so; the days after today say nothing.
        rule.onAllNodesWithText("Nothing written").assertCountEquals(0)
        rule.onNodeWithTag("granularity_WEEK").assertIsSelected()
    }

    @Test
    fun anEmptyPastDayInTheWeekSaysNothingWritten() {
        val week = weekUi()
        val body = week.body as CalendarBody.Week
        val earlier = Periods.containing(today.minusDays(7), Granularity.WEEK, DayOfWeek.MONDAY)
        val days = (0..6).map { WeekDay(earlier.start.plusDays(it.toLong()), emptyList()) }
        state = week.copy(period = earlier, body = body.copy(days = days))
        show()
        rule.onAllNodesWithText("Nothing written").assertCountEquals(7)
    }

    private fun spoken(date: LocalDate) =
        rule
            .onNodeWithTag("weekDay_$date")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString()

    @Test
    fun aWeekDayRowIsReadAsItsDateTheTimesAndFirstLinesOfItsEntries() {
        state = weekUi()
        show()
        val description = spoken(today)
        listOf("November 23, 2026", "9:05", "Coffee and a quiet start.", "1:00", "Lunch with the team.").forEach {
            assertTrue("$it in: $description", description.contains(it))
        }
    }

    @Test
    fun anEmptyPastWeekDayIsReadAsItsDateAndNothingWritten() {
        val week = weekUi()
        val earlier = Periods.containing(today.minusDays(7), Granularity.WEEK, DayOfWeek.MONDAY)
        val days = (0..6).map { WeekDay(earlier.start.plusDays(it.toLong()), emptyList()) }
        state = week.copy(period = earlier, body = (week.body as CalendarBody.Week).copy(days = days))
        show()
        val description = spoken(earlier.start)
        assertTrue(description, description.contains("Nothing written") && description.contains("November"))
    }

    @Test
    fun tappingADayInTheWeekOpensItAndFutureDaysAreDisabled() {
        state = weekUi()
        show()
        rule.onNodeWithTag("weekDay_$today").performClick()
        assertEquals(listOf(today), openedDays)
        rule.onNodeWithTag("weekDay_${today.plusDays(1)}").assertIsNotEnabled()
    }

    @Test
    fun theYearShowsEveryDayUpToTodayAndNoneAfter() {
        state = yearUi()
        show()
        rule.onNodeWithText("2026").assertIsDisplayed()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("calendarYear"))
        rule.onNodeWithTag("calendarYearDay_2026-01-01").assertExists()
        rule.onNodeWithTag("calendarYearDay_$today").assertExists()
        rule.onNodeWithTag("calendarYearDay_${today.plusDays(1)}").assertDoesNotExist()
        rule.onNodeWithText("3+ entries", useUnmergedTree = true).assertExists()
    }

    @Test
    fun yearSquaresAreShadedByTheEntryCountAndTappingOpensTheDay() {
        state = yearUi()
        show()
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("calendarYearDay_2026-03-04"))

        fun colour(date: LocalDate): Color {
            val image = rule.onNodeWithTag("calendarYearDay_$date").captureToImage().toPixelMap()
            return image[image.width / 2, image.height / 2]
        }
        val shades = listOf(2 to 28, 3 to 1, 3 to 2, 3 to 3).map { (month, day) -> LocalDate.of(2026, month, day) }
        val colours = shades.map(::colour)
        assertEquals("four distinct shades", 4, colours.map { it.toString() }.toSet().size)
        // Three or more share the darkest shade.
        assertTrue(colour(LocalDate.of(2026, 3, 4)) == colours[3])
        // More entries are darker (the page is light, the accent dark).
        assertTrue(colours.zipWithNext().all { (a, b) -> b.red + b.green + b.blue < a.red + a.green + a.blue })
        rule.onNodeWithTag("calendarYearDay_2026-03-02").performClick()
        assertEquals(listOf(LocalDate.of(2026, 3, 2)), openedDays)
        val config = rule.onNodeWithTag("calendarYearDay_2026-03-02").fetchSemanticsNode().config
        val description = config[SemanticsProperties.ContentDescription].joinToString()
        assertTrue(description, description.endsWith("2 entries"))
    }

    @Test
    fun allFourteenYearSquaresFitAt320dpAndFontScale2() {
        state = yearUi()
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        rule.onNodeWithTag("calendarList").performScrollToNode(hasTestTag("calendarYear"))
        val first = rule.onNodeWithTag("calendarYearDay_2026-01-01").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithTag("calendarYearDay_2026-01-11").getUnclippedBoundsInRoot()
        assertTrue("last square ends at ${last.right}", last.right <= 320.dp)
        assertTrue("first square starts at ${first.left}", first.left >= 0.dp)
        assertTrue("squares are ${first.width}", first.width >= 10.dp)
    }

    private companion object {
        const val FRAME_MILLIS = 16L
    }
}
