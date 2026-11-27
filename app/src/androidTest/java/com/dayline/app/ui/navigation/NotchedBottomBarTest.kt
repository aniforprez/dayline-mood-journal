package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The bar keeps its shape and icons; it only drops the unselected labels when one would not fit on a line. */
class NotchedBottomBarTest {
    @get:Rule
    val rule = createComposeRule()

    private val labels = listOf("Today", "Calendar", "Mood", "Settings")

    private fun show(
        width: Dp,
        fontScale: Float,
        selected: Int = 0,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    val icons =
                        listOf(Icons.Filled.Home, Icons.Filled.DateRange, Icons.Filled.Favorite, Icons.Filled.Settings)
                    NotchedBottomBar(
                        labels = labels,
                        startTabs = { all ->
                            (0..1).forEach { BarTab(labels[it], icons[it], it == selected, all, {}) }
                        },
                        endTabs = { all ->
                            (2..3).forEach { BarTab(labels[it], icons[it], it == selected, all, {}) }
                        },
                        modifier = Modifier.width(width),
                    )
                }
            }
        }
    }

    /** The label's own height; the merged tab node is the whole 80dp item. */
    private fun labelHeight(label: String) =
        rule.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot().height

    @Test
    fun at411dpAndFontScale1EveryLabelShowsOnOneLine() {
        show(411.dp, 1f)
        labels.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        // One line: no taller than 12sp text with its line height.
        labels.forEach { assertTrue("$it wraps", labelHeight(it) <= 20.dp) }
    }

    @Test
    fun at320dpAndFontScale2OnlyTheSelectedLabelShows() {
        show(320.dp, 2f, selected = 1)
        rule.onNodeWithText("Calendar").assertIsDisplayed()
        listOf("Today", "Mood", "Settings").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        assertTrue(labelHeight("Calendar") <= 24.dp)
    }

    @Test
    fun theSelectedLabelAlwaysShowsWhateverTheTabIs() {
        show(320.dp, 2f, selected = 3)
        rule.onNodeWithText("Settings").assertIsDisplayed()
        listOf("Today", "Calendar", "Mood").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun everyTabKeepsItsNameForTalkBackWithOrWithoutLabels() {
        show(320.dp, 2f)
        labels.forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        rule.onNodeWithContentDescription("Today").assertIsSelected()
    }

    @Test
    fun everyTabKeepsItsNameForTalkBackWhenAllLabelsShow() {
        show(411.dp, 1f)
        labels.forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
    }

    @Test
    fun theBarKeepsItsHeight() {
        show(411.dp, 1f)
        rule.onNodeWithContentDescription("Today").assertIsDisplayed()
        val tab = rule.onNodeWithContentDescription("Calendar").getUnclippedBoundsInRoot()
        assertEquals(BottomBarMetrics.BAR_HEIGHT.value, tab.height.value, 0.5f)
    }

    private fun iconCentres() =
        rule.onAllNodes(hasTestTag("barIcon"), useUnmergedTree = true).fetchSemanticsNodes().map {
            it.boundsInRoot.center.y
        }

    @Test
    fun everyIconSitsAtTheSameHeightWhenUnselectedLabelsAreHidden() {
        show(320.dp, 2f, selected = 1)
        val centres = iconCentres()
        assertEquals(4, centres.size)
        centres.forEach { assertEquals(centres[0], it, 0.5f) }
    }

    @Test
    fun everyIconSitsAtTheSameHeightWhenAllLabelsShow() {
        show(411.dp, 1f, selected = 2)
        val centres = iconCentres()
        assertEquals(4, centres.size)
        centres.forEach { assertEquals(centres[0], it, 0.5f) }
    }

    @Test
    fun at360dpAndFontScale1EveryLabelStillShows() {
        show(360.dp, 1f, selected = 2)
        labels.forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }
}
