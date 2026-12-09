package com.dayline.app.ui.tablet

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The screens in tablet and unfolded-foldable windows (forced sizes, with an AppLayout built from them): side panes
 * that grow with the window but not without end, reading columns that stop growing, and the whole of Calendar and
 * Mood on screen without scrolling when the window is tall.
 */
class TabletLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val facts = WindowFacts()
    private val tablet = DpSize(840.dp, 900.dp)
    private val wideTablet = DpSize(1280.dp, 800.dp)
    private val shortTablet = DpSize(840.dp, 700.dp)
    private val portraitTablet = DpSize(800.dp, 1280.dp)
    private val phoneOnItsSide = DpSize(800.dp, 360.dp)

    private fun show(
        size: DpSize,
        screen: @Composable (DpSize) -> Unit,
    ) {
        rule.setContent { ForcedWindow(size, facts) { screen(size) } }
        rule.waitForIdle()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow

    private fun Float.dp() = this / facts.density

    @Test
    fun calendarSidePaneGrowsOnAWideTabletAndItsGridStopsGrowing() {
        show(wideTablet) { Screens.Calendar(it) }
        val side = bounds("sidePane")
        val grid = bounds("calendarGrid")
        assertTrue("side pane wider than a phone's: ${side.width.dp()} dp", side.width.dp() >= 360f)
        assertTrue("side pane not absurd: ${side.width.dp()} dp", side.width.dp() <= 440.5f)
        assertTrue("the grid stops growing: ${grid.width.dp()} dp", grid.width.dp() <= 640.5f)
        rule.onNodeWithTag("calendarGrid").assertIsDisplayed()
    }

    @Test
    fun calendarOnAPortraitTabletShowsTheWholeMonthAndItsDay() {
        show(portraitTablet) { Screens.Calendar(it) }
        val day = bounds("selectedDayBlock")
        val grid = bounds("calendarGrid")
        assertTrue("the whole grid is on screen, above the day: $grid", grid.top >= 0f && grid.bottom <= day.top + 1f)
        rule.onNodeWithTag("calendarDay_2026-11-30").assertIsDisplayed()
        rule.onNodeWithTag("calendarDay_2026-11-10").assertIsDisplayed()
        assertTrue("the grid stops growing: ${grid.width.dp()} dp", grid.width.dp() <= 640.5f)
    }

    private fun assertMoodFitsWithoutScrolling(size: DpSize) {
        show(size) { Screens.Mood(it) }
        val side = bounds("sidePane")
        val mix = bounds("moodMix_4")
        assertTrue("the mood mix is inside the side pane without scrolling: $mix in $side", mix.bottom <= side.bottom)
        rule.onNodeWithTag("moodMix_4").assertIsDisplayed()
        val trend = bounds("moodTrend")
        assertTrue("the trend stops growing: ${trend.width.dp()} dp", trend.width.dp() <= 640.5f)
    }

    @Test
    fun moodFitsAnUnfoldedTabletWithoutScrolling() = assertMoodFitsWithoutScrolling(tablet)

    @Test
    fun moodFitsAShortTabletWithoutScrolling() = assertMoodFitsWithoutScrolling(shortTablet)

    @Test
    fun moodFitsAPortraitTabletWithoutScrolling() = assertMoodFitsWithoutScrolling(portraitTablet)

    @Test
    fun homeSidePaneGrowsOnAWideTabletAndItsTimelineStopsGrowing() {
        show(wideTablet) { Screens.Home(it) }
        val side = bounds("homeSidePane")
        val day = bounds("homeDay")
        assertTrue("side pane wider than a phone's: ${side.width.dp()} dp", side.width.dp() >= 400f)
        assertTrue("side pane not absurd: ${side.width.dp()} dp", side.width.dp() <= 480.5f)
        assertTrue("the timeline stops growing: ${day.width.dp()} dp", day.width.dp() <= 640.5f)
    }

    private fun assertReadingColumn(
        tag: String,
        screen: @Composable (DpSize) -> Unit,
    ) {
        show(tablet, screen)
        val list = bounds(tag)
        assertTrue("$tag stops growing: ${list.width.dp()} dp", list.width.dp() <= 640.5f)
        assertTrue("$tag is not squeezed: ${list.width.dp()} dp", list.width.dp() >= 600f)
        assertEquals("$tag is centered", list.left.dp(), 840f - list.right.dp(), 1f)
    }

    @Test
    fun settingsStopsGrowingOnATablet() = assertReadingColumn("settingsList") { Screens.Settings(it) }

    @Test
    fun aDayStopsGrowingOnATablet() = assertReadingColumn("dayList") { Screens.Day(it) }

    @Test
    fun searchResultsStopGrowingOnATablet() = assertReadingColumn("searchResults") { Screens.Search(it) }

    @Test
    fun aPhoneOnItsSideKeepsItsFullWidthScreens() {
        show(phoneOnItsSide) { Screens.Settings(it) }
        assertEquals(800f, bounds("settingsList").width.dp(), 1f)
    }
}
