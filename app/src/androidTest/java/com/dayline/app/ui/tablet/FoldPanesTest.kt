package com.dayline.app.ui.tablet

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * A book posture (a vertical fold that separates or occludes the display): two-pane screens split exactly at the
 * fold and nothing sits across the hinge; one-pane screens stay on one side of it. The hinge is injected into the
 * AppLayout, in a forced 840 x 900 window.
 */
class FoldPanesTest {
    @get:Rule
    val rule = createComposeRule()

    private val facts = WindowFacts()
    private val window = DpSize(840.dp, 900.dp)

    private fun show(
        hinge: Hinge,
        rtl: Boolean = false,
        rail: Dp = 0.dp,
        screen: @Composable (DpSize) -> Unit,
    ) {
        rule.setContent {
            ForcedWindow(window, facts, hinge = hinge, rtl = rtl, railWidth = rail) {
                screen(DpSize(window.width - rail, window.height))
            }
        }
        rule.waitForIdle()
        rule.waitForIdle()
    }

    /** Right to left: the side pane is the right one, so it starts at the fold's right edge. */
    private fun assertSplitAtTheFoldRtl(
        sideTag: String,
        mainTag: String,
    ) {
        val fold = hinge()
        val side = bounds(sideTag)
        val main = bounds(mainTag)
        assertEquals(
            "the side pane starts at the fold's right edge: $side, $fold",
            fold.right.toFloat(),
            side.left,
            1.5f,
        )
        assertTrue("the main pane ends at the fold's left edge: $main, $fold", main.right <= fold.left + 1.5f)
        assertTrue("the main pane is not cut: $main", main.width > 100f)
    }

    private val offCentre = Hinge(left = 408.dp, width = 24.dp)

    @Test
    fun rtlCalendarSplitsAtTheFoldBesideARail() {
        show(offCentre, rtl = true, rail = 200.dp) { Screens.Calendar(it) }
        assertSplitAtTheFoldRtl("sidePane", "calendarList")
    }

    @Test
    fun rtlMoodSplitsAtTheFoldBesideARail() {
        show(offCentre, rtl = true, rail = 200.dp) { Screens.Mood(it) }
        assertSplitAtTheFoldRtl("sidePane", "moodList")
    }

    @Test
    fun rtlHomeSplitsAtTheFoldBesideARail() {
        show(offCentre, rtl = true, rail = 200.dp) { Screens.Home(it) }
        assertSplitAtTheFoldRtl("homeSidePane", "homeDay")
    }

    @Test
    fun rtlSettingsStaysOnOneSideOfTheFoldBesideARail() {
        show(offCentre, rtl = true, rail = 200.dp) { Screens.Settings(it) }
        assertOneSide("settingsList")
    }

    @Test
    fun ltrSettingsStaysOnOneSideOfTheFoldBesideARail() {
        show(offCentre, rail = 200.dp) { Screens.Settings(it) }
        assertOneSide("settingsList")
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow

    private fun hinge() = checkNotNull(facts.hinge)

    private fun assertSplitAtTheFold(
        sideTag: String,
        mainTag: String,
    ) {
        val fold = hinge()
        val side = bounds(sideTag)
        val main = bounds(mainTag)
        assertEquals("the side pane ends at the fold's left edge: $side, $fold", fold.left.toFloat(), side.right, 1.5f)
        assertTrue(
            "the main pane starts at or after the fold's right edge: $main, $fold",
            main.left >= fold.right - 1.5f,
        )
        assertTrue("the main pane is not cut: $main", main.width > 100f)
        assertTrue("nothing across the hinge", side.right <= fold.left + 1.5f && main.left >= fold.right - 1.5f)
    }

    private fun assertOneSide(tag: String) {
        val fold = hinge()
        val node = bounds(tag)
        val across = node.left < fold.right - 1.5f && node.right > fold.left + 1.5f
        assertTrue("$tag is not across the hinge: $node, $fold", !across)
    }

    @Test
    fun calendarSplitsAtTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Calendar(it) }
        assertSplitAtTheFold("sidePane", "calendarList")
    }

    @Test
    fun moodSplitsAtTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Mood(it) }
        assertSplitAtTheFold("sidePane", "moodList")
    }

    @Test
    fun homeSplitsAtTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Home(it) }
        assertSplitAtTheFold("homeSidePane", "homeDay")
    }

    @Test
    fun aHingeWithNoWidthStillSplitsExactlyThere() {
        show(Hinge(left = 420.dp, width = 0.dp)) { Screens.Calendar(it) }
        assertSplitAtTheFold("sidePane", "calendarList")
        assertEquals(bounds("sidePane").right, bounds("calendarList").left, 1.5f)
    }

    @Test
    fun aFoldOffCentreSplitsWhereItIs() {
        show(Hinge(left = 300.dp, width = 24.dp)) { Screens.Calendar(it) }
        assertSplitAtTheFold("sidePane", "calendarList")
    }

    @Test
    fun settingsStaysOnOneSideOfTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Settings(it) }
        assertOneSide("settingsList")
        assertNotNull(facts.hinge)
    }

    @Test
    fun aDayStaysOnOneSideOfTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Day(it) }
        assertOneSide("dayList")
    }

    @Test
    fun searchStaysOnOneSideOfTheFold() {
        show(Hinge(left = 408.dp, width = 24.dp)) { Screens.Search(it) }
        assertOneSide("searchResults")
    }
}
