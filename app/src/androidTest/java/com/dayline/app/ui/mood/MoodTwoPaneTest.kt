package com.dayline.app.ui.mood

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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.common.yearRows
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
import java.time.LocalDate
import kotlin.math.abs

/**
 * Mood in a wide window (800 x 360): the title, switch, period, stacked stat cards and the mood mix in a fixed left
 * pane, the trend (or the year in squares) on the right, at the height of the window.
 */
class MoodTwoPaneTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val levels = mapOf(LocalDate.of(2026, 11, 10) to 4, LocalDate.of(2026, 11, 14) to 2)
    private val landscape = DpSize(800.dp, 360.dp)
    private val portrait = DpSize(411.dp, 900.dp)

    private fun ui(granularity: Granularity = Granularity.MONTH): MoodUi {
        val period = Periods.containing(today, granularity, DayOfWeek.MONDAY)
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
            canGoNext = true,
            recorded = levels.size,
            counted = period.daysThrough(today),
            run = 1,
            mix = moodMix(levels.values),
            body = body,
        )
    }

    private var state by mutableStateOf(ui())
    private val steps = mutableListOf<String>()
    private val granularities = mutableListOf<Granularity>()
    private val opened = mutableListOf<LocalDate>()
    private var forcedDensity = 1f

    private fun show(size: DpSize = landscape) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    // A forced size scales the density, so pixels are converted with the density the screen sees.
                    forcedDensity = LocalDensity.current.density
                    val layout = AppLayout(WindowSizeClass(size.width.value.toInt(), size.height.value.toInt()))
                    CompositionLocalProvider(LocalAppLayout provides layout) {
                        MoodContent(
                            state = state,
                            actions =
                                MoodActions(
                                    onPrevious = { steps += "previous" },
                                    onNext = { steps += "next" },
                                    onGranularity = { granularities += it },
                                    onOpenDay = { opened += it },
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

    @Test
    fun theHeaderAndStatsAreInTheLeftPaneAndTheTrendIsOnTheRightWithoutScrolling() {
        show()
        rule.onNodeWithTag("sidePane").assertIsDisplayed()
        rule.onNodeWithTag("moodTrend").assertIsDisplayed()
        val side = bounds("sidePane")
        val trend = bounds("moodTrend")
        assertTrue("the side pane is on the left: $side, $trend", side.right <= trend.left + 1f)
        assertTrue("side pane at most 320 dp wide: $side", side.width <= 320f * forcedDensity + 1f)
        assertTrue("the trend gets the rest: $trend", trend.width >= 300f * forcedDensity)
        assertTrue("the whole trend is on screen: $trend", trend.top >= 0f && trend.bottom <= 360f * forcedDensity + 1f)
        listOf("tabTitle", "granularity_MONTH", "periodLabel", "stat_first", "stat_second").forEach {
            val node = bounds(it)
            assertTrue("$it inside the side pane: $node in $side", node.left >= side.left && node.right <= side.right)
        }
        val first = bounds("stat_first")
        val second = bounds("stat_second")
        assertTrue("the stat cards are stacked: $first, $second", first.bottom <= second.top + 1f)
        assertTrue("the cards share the width", abs(first.width - second.width) < 2f)
    }

    @Test
    fun theMoodMixIsInTheLeftPane() {
        show()
        // The left pane is as tall as the window; the mix is below the stats and the pane scrolls to it.
        rule.onNodeWithTag("moodMix_5").performScrollTo().assertIsDisplayed()
        val side = bounds("sidePane")
        val mix = bounds("moodMix_5")
        assertTrue("the mix is inside the side pane: $mix in $side", mix.left >= side.left && mix.right <= side.right)
        assertTrue(
            "the mix is inside the pane's height: $mix in $side",
            mix.top >= side.top && mix.bottom <= side.bottom,
        )
        rule.onNodeWithTag("moodMix_1").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun switchingAndPagingStillWork() {
        show()
        rule.onNodeWithTag("granularity_WEEK").performClick()
        rule.onNodeWithTag("granularity_YEAR").performClick()
        rule.onNodeWithContentDescription("Previous period").performClick()
        rule.onNodeWithContentDescription("Next period").performClick()
        assertEquals(listOf(Granularity.WEEK, Granularity.YEAR), granularities)
        assertEquals(listOf("previous", "next"), steps)
    }

    @Test
    fun theYearShowsInTheRightPane() {
        state = ui(Granularity.YEAR)
        show()
        val side = bounds("sidePane")
        rule.onNodeWithTag("moodYear").assertIsDisplayed()
        assertTrue("the year is right of the side pane", bounds("moodYear").left >= side.right - 1f)
        rule.onNodeWithTag("moodList").performScrollToNode(hasTestTag("moodDay_${LocalDate.of(2026, 11, 10)}"))
        rule.onNodeWithTag("moodDay_${LocalDate.of(2026, 11, 10)}").performClick()
        assertEquals(listOf(LocalDate.of(2026, 11, 10)), opened)
    }

    @Test
    fun aPortraitPhoneHasNoSidePaneAndTheStatsSitSideBySide() {
        show(portrait)
        rule.onAllNodesWithTag("sidePane").assertCountEquals(0)
        val first = bounds("stat_first")
        val second = bounds("stat_second")
        assertTrue("the stat cards are side by side", first.right <= second.left + 1f)
        assertTrue("same row", abs(first.top - second.top) < 2f)
    }
}
