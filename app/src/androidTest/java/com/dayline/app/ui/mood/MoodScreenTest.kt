package com.dayline.app.ui.mood

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.common.yearRows
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPaletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

class MoodScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val goodDay = LocalDate.of(2026, 11, 10)
    private val lowDay = LocalDate.of(2026, 11, 14)
    private val emptyDay = LocalDate.of(2026, 11, 12)
    private val levels = mapOf(goodDay to 4, lowDay to 2)

    private fun period(granularity: Granularity) = Periods.containing(today, granularity, DayOfWeek.MONDAY)

    private fun ui(
        granularity: Granularity = Granularity.MONTH,
        levels: Map<LocalDate, Int> = this.levels,
        loaded: Boolean = true,
        canGoNext: Boolean = false,
        run: Int = 3,
    ): MoodUi {
        val period = period(granularity)
        val body =
            if (granularity == Granularity.YEAR) {
                MoodBody.Year(yearRows(period.start.year, DayOfWeek.MONDAY, today), levels)
            } else {
                val dates = generateSequence(period.start) { it.plusDays(1) }.takeWhile { it <= period.end }.toList()
                MoodBody.Trend(dates, dates.map { if (it <= today) levels[it] else null })
            }
        return MoodUi(
            period = period,
            today = today,
            canGoNext = canGoNext,
            recorded = levels.size,
            counted = period.daysThrough(today),
            run = run,
            mix = moodMix(levels.values),
            body = body,
            loaded = loaded,
        )
    }

    private var state by mutableStateOf(ui())
    private val openedDays = mutableListOf<LocalDate>()
    private val steps = mutableListOf<String>()
    private val granularities = mutableListOf<Granularity>()
    private var barPadding = 0.dp

    @Composable
    private fun Mood(modifier: Modifier = Modifier) {
        MoodContent(
            state = state,
            actions =
                MoodActions(
                    onPrevious = { steps += "previous" },
                    onNext = { steps += "next" },
                    onGranularity = { granularities += it },
                    onOpenDay = { openedDays += it },
                ),
            modifier = modifier,
            firstDay = DayOfWeek.MONDAY,
        )
    }

    private fun show(
        width: Dp = 360.dp,
        height: Dp = 640.dp,
        fontScale: Float = 1f,
        mode: ThemeMode = ThemeMode.LIGHT,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalBottomBarPadding provides barPadding,
            ) {
                DaylineTheme(mode, ColorTheme.DAYLINE) {
                    Surface { Mood(Modifier.size(width, height)) }
                }
            }
        }
    }

    private fun trend() = rule.onNodeWithTag("moodTrend")

    /** Taps the trend at the point of day [index] of [count], on the line of [level]. */
    private fun tapPoint(
        index: Int,
        count: Int,
        level: Int,
    ) {
        trend().performTouchInput {
            val radius = 4.dp.toPx()
            val plotHeight = 120.dp.toPx() - 2 * radius
            click(Offset(radius + trendX(index, count, width - 2 * radius), radius + trendY(level, plotHeight)))
        }
    }

    @Test
    fun theHeaderIsTheTitleThenTheSwitchThenThePeriodWithArrows() {
        show()
        val title = rule.onNodeWithTag("tabTitle").assertIsDisplayed().getUnclippedBoundsInRoot()
        val switch = rule.onNodeWithTag("granularity_MONTH").getUnclippedBoundsInRoot()
        val label = rule.onNodeWithTag("periodLabel").getUnclippedBoundsInRoot()
        rule.onNodeWithText("Mood").assertIsDisplayed()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        assertTrue(title.bottom <= switch.top && switch.bottom <= label.top)
        // The arrows are at the end of the label's row.
        val previous = rule.onNodeWithContentDescription("Previous period").getUnclippedBoundsInRoot()
        val next = rule.onNodeWithContentDescription("Next period").getUnclippedBoundsInRoot()
        assertTrue(label.right <= previous.left + 1.dp && previous.right <= next.left + 1.dp)
        listOf("Week", "Month", "Year").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithTag("granularity_MONTH").assertIsSelected()
    }

    @Test
    fun theSwitchReportsTheChosenGranularity() {
        show()
        rule.onNodeWithTag("granularity_WEEK").performClick()
        rule.onNodeWithTag("granularity_YEAR").performClick()
        assertEquals(listOf(Granularity.WEEK, Granularity.YEAR), granularities)
    }

    @Test
    fun nextIsOffOnThePeriodHoldingTodayAndBothArrowsReport() {
        show()
        rule.onNodeWithContentDescription("Next period").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Previous period").performClick()
        assertEquals(listOf("previous"), steps)
        state = ui(canGoNext = true)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Next period").assertIsEnabled().performClick()
        assertEquals(listOf("previous", "next"), steps)
    }

    @Test
    fun theStatsAreDaysRecordedOfTheDaysSoFarAndTheRun() {
        show()
        rule.onNodeWithText("2 of 23").assertIsDisplayed()
        rule.onNodeWithText("days recorded").assertIsDisplayed()
        rule.onNodeWithText("3").assertIsDisplayed()
        rule.onNodeWithText("days in a row").assertIsDisplayed()
        state = ui(run = 1)
        rule.waitForIdle()
        rule.onNodeWithText("day in a row").assertIsDisplayed()
    }

    @Test
    fun theMixShowsCountsPerLevelBestFirstAndNoAverage() {
        state = ui(levels = levels + mapOf(emptyDay to 4))
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodMix_1"))

        fun description(level: Int) =
            rule.onNodeWithTag("moodMix_$level").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]

        assertEquals(listOf("Good, 2 days"), description(4))
        assertEquals(listOf("Low, 1 day"), description(2))
        assertEquals(listOf("Great, 0 days"), description(5))
        val tops = (5 downTo 1).map { rule.onNodeWithTag("moodMix_$it").getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun theMonthCalendarGridIsGone() {
        show()
        rule.onAllNodesWithTag("moodGrid").assertCountEquals(0)
        rule.onAllNodesWithTag("moodDay_$goodDay").assertCountEquals(0)
        rule.onAllNodesWithTag("moodDetail").assertCountEquals(0)
    }

    @Test
    fun theTrendHasItsDescription() {
        show()
        val text = trend().fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Mood trend for November 2026: 2 days recorded"), text)
    }

    @Test
    fun theTrendSaysNothingBeforeThePeriodHasLoaded() {
        state = ui(loaded = false, levels = emptyMap())
        show()
        assertNull(trend().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
        state = ui()
        rule.waitForIdle()
        assertEquals(
            listOf("Mood trend for November 2026: 2 days recorded"),
            trend().fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )
    }

    @Test
    fun tappingAPointOpensThatDayAndTappingAGapOpensNothing() {
        show()
        tapPoint(goodDay.dayOfMonth - 1, 30, 4)
        assertEquals(listOf(goodDay), openedDays)
        tapPoint(lowDay.dayOfMonth - 1, 30, 2)
        assertEquals(listOf(goodDay, lowDay), openedDays)
        tapPoint(emptyDay.dayOfMonth - 1, 30, 3)
        assertEquals(listOf(goodDay, lowDay), openedDays)
    }

    @Test
    fun theWeekShowsItsSevenDaysAndTapsOpenTheirDay() {
        state = ui(Granularity.WEEK, levels = mapOf(today to 5))
        show()
        val labelConfig = rule.onNodeWithTag("periodLabel").fetchSemanticsNode().config
        val label = labelConfig[SemanticsProperties.Text].joinToString()
        listOf("Nov", "23", "29").forEach { assertTrue("$it in $label", label.contains(it)) }
        rule.onNodeWithTag("granularity_WEEK").assertIsSelected()
        rule.onNodeWithText("1 of 1").assertIsDisplayed()
        tapPoint(0, 7, 5)
        assertEquals(listOf(today), openedDays)
    }

    private fun assertDotsTakeTheMoodColours(mode: ThemeMode) {
        state = ui(Granularity.WEEK, levels = mapOf(today to 5))
        show(mode = mode)
        val palette = moodPaletteFor(dark = mode == ThemeMode.DARK)
        val image = trend().captureToImage().toPixelMap()
        val density = rule.density.density
        val radius = 4 * density
        // Today is the first day of the week: its point is at the left edge of the plot, on the level 5 line.
        val x = radius.toInt()
        val y = (radius + trendY(5, 120 * density - 2 * radius)).toInt()
        assertSame(palette.of(5).strong, image[x, y], "$mode dot")
    }

    @Test
    fun theTrendsPointsTakeTheMoodColoursInLight() = assertDotsTakeTheMoodColours(ThemeMode.LIGHT)

    @Test
    fun theTrendsPointsTakeTheMoodColoursInDark() = assertDotsTakeTheMoodColours(ThemeMode.DARK)

    @Test
    fun theYearShowsEveryDayUpToTodayAsASquareAndNoneAfter() {
        state = ui(Granularity.YEAR)
        show()
        rule.onNodeWithText("2026").assertIsDisplayed()
        rule.onNodeWithText("Year in pixels").assertIsDisplayed()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodYear"))
        rule.onNodeWithTag("moodDay_2026-01-01").assertExists()
        rule.onNodeWithTag("moodDay_$today").assertExists()
        rule.onNodeWithTag("moodDay_${today.plusDays(1)}").assertDoesNotExist()
        // A month name is on the row where the month starts, and only there.
        rule.onNodeWithTag("yearMonth_NOVEMBER", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("yearMonth_DECEMBER", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aYearSquareIsColouredByItsMoodAndTappingItOpensThatDay() {
        state = ui(Granularity.YEAR)
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodDay_$goodDay"))
        val palette = moodPaletteFor(dark = false)
        val square = rule.onNodeWithTag("moodDay_$goodDay")
        val image = square.captureToImage().toPixelMap()
        assertSame(palette.of(4).strong, image[image.width / 2, image.height / 2], "good day")
        square.performClick()
        assertEquals(listOf(goodDay), openedDays)
        val none = rule.onNodeWithTag("moodDay_$emptyDay").captureToImage().toPixelMap()
        assertTrue("no mood is faint", none[none.width / 2, none.height / 2] != palette.of(4).strong)
    }

    @Test
    fun allFourteenSquaresFitAt320dpAndFontScale2() {
        state = ui(Granularity.YEAR)
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodYear"))
        // The row of 2026-01-01: Monday first, so 29 December to 11 January; its last square is 11 January.
        val first = rule.onNodeWithTag("moodDay_2026-01-01").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithTag("moodDay_2026-01-11").getUnclippedBoundsInRoot()
        assertTrue("last square ends at ${last.right}", last.right <= 320.dp)
        assertTrue("first square starts at ${first.left}", first.left >= 0.dp)
        assertTrue("squares are ${first.width}", first.width >= 10.dp)
    }

    @Test
    fun theHeaderAndStatsFitAt320dpAndFontScale2() {
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        rule.onNodeWithText("Mood").assertIsDisplayed()
        rule.onNodeWithText("November 2026").assertIsDisplayed()
        Granularity.entries.forEach { rule.onNodeWithTag("granularity_${it.name}").assertIsDisplayed() }
        rule.onNodeWithTag("stat_first").assertIsDisplayed()
        rule.onNodeWithTag("stat_second").assertIsDisplayed()
    }

    @Test
    fun theLastContentClearsThePlusButton() {
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodMix_1"))
        rule.onNodeWithTag("moodList").performTouchInput { swipeUp() }
        val list = rule.onNodeWithTag("moodList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithTag("moodMix_1").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last $last list $list", last.bottom <= clear)
    }

    @Test
    fun theLastContentClearsTheBarAndTheButtonWhenTheContentDrawsUnderThem() {
        barPadding = 80.dp
        show()
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodMix_1"))
        rule.onNodeWithTag("moodList").performTouchInput { swipeUp() }
        val list = rule.onNodeWithTag("moodList").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithTag("moodMix_1").getUnclippedBoundsInRoot()
        val clear = list.bottom - 80.dp - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last $last list $list", last.bottom <= clear)
    }

    private fun assertSame(
        expected: Color,
        actual: Color,
        message: String,
    ) {
        val distance =
            abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
        assertTrue("$message: expected $expected but was $actual", distance < 0.06f)
    }
}
