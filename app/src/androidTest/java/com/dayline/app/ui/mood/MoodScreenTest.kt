package com.dayline.app.ui.mood

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.dayline.app.ui.calendar.CellEmoji
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class MoodScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val november = YearMonth.of(2026, 11)
    private val goodDay = LocalDate.of(2026, 11, 10)
    private val lowDay = LocalDate.of(2026, 11, 14)
    private val emptyDay = LocalDate.of(2026, 11, 12)

    private val twoCheckins = listOf(DayCheckin(1, LocalTime.of(8, 30), 4), DayCheckin(2, LocalTime.of(19, 5), 2))

    private fun levelOf(date: LocalDate): Int? =
        when (date) {
            goodDay -> 4
            lowDay -> 2
            else -> null
        }

    /** November 2026 with the week starting on Monday; the 1st is a Sunday. */
    private fun ui(
        month: YearMonth = november,
        selected: LocalDate? = goodDay,
        loaded: Boolean = true,
        levelOf: (LocalDate) -> Int? = this::levelOf,
        explicit: Boolean = true,
        checkins: List<DayCheckin> = twoCheckins,
    ): MoodUi {
        val days = (1..month.lengthOfMonth()).map { month.atDay(it).let { date -> date to levelOf(date) } }
        val lead = (month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        val cells = List(lead) { null } + days.map { it.first }
        val weeks = (cells + List((7 - cells.size % 7) % 7) { null }).chunked(7)
        return MoodUi(
            month = month,
            days = days,
            selected = selected,
            trend = days.map { it.second },
            weeks = weeks,
            today = today,
            selectedMood = selected?.let(levelOf),
            selectedIsExplicit = explicit,
            selectedCheckins = checkins,
            loaded = loaded,
        )
    }

    private var state by mutableStateOf(ui())
    private val selects = mutableListOf<LocalDate>()
    private val openedDays = mutableListOf<LocalDate>()
    private val monthSteps = mutableListOf<String>()

    @Composable
    private fun Mood(modifier: Modifier = Modifier) {
        MoodContent(
            state = state,
            actions =
                MoodActions(
                    onPreviousMonth = { monthSteps += "previous" },
                    onNextMonth = { monthSteps += "next" },
                    onSelect = { selects += it },
                    onOpenDay = { openedDays += it },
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
                    Surface { Mood(Modifier.size(width, height)) }
                }
            }
        }
    }

    private fun day(date: LocalDate) = rule.onNodeWithTag("moodDay_$date")

    /** The check-in rows of the detail, each tagged `moodCheckin_<id>`. */
    private fun checkinRows() =
        rule.onAllNodes(
            SemanticsMatcher("is a check-in row") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("moodCheckin_") == true
            },
        )

    private fun description(date: LocalDate): String =
        day(date).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    private fun clickLabel(date: LocalDate): String? =
        day(date).fetchSemanticsNode().config[SemanticsActions.OnClick].label

    @Test
    fun showsTheMonthTitleAndEveryDateOfIt() {
        show()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        (1..30).forEach { day(november.atDay(it)).assertExists() }
        rule.onNodeWithTag("moodDay_2026-12-01").assertDoesNotExist()
    }

    @Test
    fun cellsShowOnlyTheMoodEmojiAndBlankWhenThereIsNone() {
        show()

        fun inCell(date: LocalDate) = hasAnyAncestor(hasTestTag("moodDay_$date"))

        fun emoji(
            date: LocalDate,
            value: String,
        ) = rule.onAllNodes(SemanticsMatcher.expectValue(CellEmoji, value) and inCell(date), useUnmergedTree = true)
        emoji(goodDay, "🙂").assertCountEquals(1)
        emoji(lowDay, "😕").assertCountEquals(1)
        // A day without a mood has a blank emoji slot, and no pips on any day here.
        emoji(emptyDay, "").assertCountEquals(1)
        rule.onAllNodes(hasTestTag("pip") and inCell(emptyDay), useUnmergedTree = true).assertCountEquals(0)
        assertTrue(description(goodDay), description(goodDay).contains("Good mood"))
        assertTrue(description(emptyDay), description(emptyDay).contains("no mood"))
    }

    @Test
    fun theMergedCellHasNoTextAndExactlyItsDescription() {
        show()
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
        val config = day(goodDay).fetchSemanticsNode().config
        // The number and the emoji must not leak into the cell's node: a screen reader says the description only.
        assertNull(config.getOrNull(SemanticsProperties.Text))
        assertEquals(listOf("${format.format(goodDay)}, Good mood"), config[SemanticsProperties.ContentDescription])
        val empty = day(emptyDay).fetchSemanticsNode().config
        assertNull(empty.getOrNull(SemanticsProperties.Text))
        assertEquals(listOf("${format.format(emptyDay)}, no mood"), empty[SemanticsProperties.ContentDescription])
    }

    @Test
    fun aFirstTapSelectsAndASecondTapOnTheSelectedDayOpensIt() {
        show()
        day(lowDay).performClick()
        assertEquals(listOf(lowDay), selects)
        assertTrue(openedDays.isEmpty())
        day(goodDay).performClick()
        assertEquals(listOf(goodDay), openedDays)
        assertEquals(listOf(lowDay), selects)
    }

    @Test
    fun aSelectedDayWithNothingOpensTheDayScreenToo() {
        state = ui(selected = emptyDay, checkins = emptyList())
        show()
        day(emptyDay).performClick()
        assertEquals(listOf(emptyDay), openedDays)
    }

    @Test
    fun clickLabelsSaySelectOrOpenDay() {
        show()
        assertEquals("Select", clickLabel(lowDay))
        assertEquals("Open day", clickLabel(goodDay))
        day(goodDay).assertIsSelected()
    }

    @Test
    fun futureDaysAreDisabledAndTodayIsMarked() {
        show()
        val future = today.plusDays(1)
        day(future).assertIsNotEnabled()
        day(today).assertIsEnabled()
        day(future).performClick()
        assertTrue(selects.isEmpty() && openedDays.isEmpty())
        assertTrue(description(today).startsWith("Today"))
    }

    @Test
    fun theDetailShowsTheDaysMoodHowItWasSetAndItsCheckins() {
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodDetail"))
        rule.onNodeWithTag("moodDetail").assertIsDisplayed()
        rule.onNodeWithText("Good").assertIsDisplayed()
        rule.onNodeWithText("set for the day").assertIsDisplayed()
        checkinRows().assertCountEquals(2)
    }

    @Test
    fun aMoodFromTheLatestCheckinSaysSo() {
        state = ui(explicit = false)
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodDetail"))
        rule.onNodeWithText("auto · from last check-in").assertIsDisplayed()
    }

    @Test
    fun aSelectedDayWithNoMoodSaysSo() {
        state = ui(selected = emptyDay, checkins = emptyList())
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodDetail"))
        rule.onNodeWithText("No mood yet").assertIsDisplayed()
        checkinRows().assertCountEquals(0)
    }

    @Test
    fun nothingIsSelectedAfterAMonthChangeSoThereIsNoDetail() {
        state = ui(month = YearMonth.of(2026, 10), selected = null, checkins = emptyList())
        show()
        rule.onAllNodesWithTag("moodDetail").assertCountEquals(0)
    }

    @Test
    fun theTrendLineHasItsDescription() {
        show()
        val text = rule.onNodeWithTag("moodTrend").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Mood trend for November 2026: 2 days recorded"), text)
    }

    @Test
    fun theTrendSaysNothingBeforeTheMonthHasLoaded() {
        state = ui(loaded = false, levelOf = { null }, selected = null, checkins = emptyList())
        show()
        // Still drawn, but with no description, so a screen reader never reads "0 days recorded" too early.
        val config = rule.onNodeWithTag("moodTrend").fetchSemanticsNode().config
        assertNull(config.getOrNull(SemanticsProperties.ContentDescription))
        state = ui()
        rule.waitForIdle()
        val loaded = rule.onNodeWithTag("moodTrend").fetchSemanticsNode().config
        assertEquals(
            listOf("Mood trend for November 2026: 2 days recorded"),
            loaded[SemanticsProperties.ContentDescription],
        )
    }

    @Test
    fun anEmptyMonthStillDrawsTheTrendWithZeroDays() {
        state = ui(levelOf = { null }, selected = null, checkins = emptyList())
        show()
        val text = rule.onNodeWithTag("moodTrend").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Mood trend for November 2026: 0 days recorded"), text)
        rule.onNodeWithTag("moodTrend").assertExists()
    }

    @Test
    fun theMonthButtonsReportPreviousAndNextAndCannotPassTheCurrentMonth() {
        show()
        rule.onNodeWithContentDescription("Next month").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Previous month").performClick()
        assertEquals(listOf("previous"), monthSteps)
    }

    @Test
    fun theLastContentClearsThePlusButton() {
        state = ui(checkins = (1..12).map { DayCheckin(it.toLong(), LocalTime.of(6 + it / 2, it % 2 * 30), 3) })
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodCheckin_12"))
        // Scrolling to the row only brings it into view; a swipe goes on to the end of the list.
        rule.onNodeWithTag("moodList").performTouchInput { swipeUp() }
        val list = rule.onNodeWithTag("moodList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithTag("moodCheckin_12").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last $last list $list", last.bottom <= clear)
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
        listOf(goodDay, emptyDay, today).forEach { day(it).assertHeightIsAtLeast(48.dp) }
        assertTrue("cell is ${seventh.width}", seventh.width >= 40.dp)
        rule.onNodeWithText("November 2026").assertIsDisplayed()
    }

    @Test
    fun cellsAreAtLeast48dpTallAtNormalSize() {
        show()
        listOf(goodDay, emptyDay, today).forEach { day(it).assertHeightIsAtLeast(48.dp) }
    }
}
