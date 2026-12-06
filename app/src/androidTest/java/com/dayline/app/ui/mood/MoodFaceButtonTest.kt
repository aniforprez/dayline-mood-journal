package com.dayline.app.ui.mood

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.ui.day.TimelinePosition
import com.dayline.app.ui.home.NowRow
import com.dayline.app.ui.quickmood.QuickMoodSheet
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The pressed highlight of a mood face is a circle just around the face (tagged [MOOD_FACE_HIGHLIGHT_TAG]), while the
 * touch target stays the whole, at least 48dp, cell.
 */
class MoodFaceButtonTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { content() } }
    }

    private fun assertRoundHighlights(
        buttonMatcher: SemanticsMatcher,
        faceSizeAtMost: Int,
    ) {
        val highlights = rule.onAllNodesWithTag(MOOD_FACE_HIGHLIGHT_TAG, useUnmergedTree = true)
        highlights.assertCountEquals(5)
        val buttons = rule.onAllNodes(buttonMatcher)
        buttons.assertCountEquals(5)
        repeat(5) { i ->
            val highlight = highlights[i].getUnclippedBoundsInRoot()
            val button = buttons[i].getUnclippedBoundsInRoot()
            assertEquals("highlight $i is a circle's square", highlight.width.value, highlight.height.value, 0.5f)
            assertTrue(
                "highlight ${highlight.width} is smaller than its cell ${button.width}",
                highlight.width < button.width,
            )
            assertTrue(
                "highlight lies inside the target",
                highlight.left >= button.left && highlight.right <= button.right,
            )
            assertTrue("highlight is only just bigger than the face", highlight.width.value <= faceSizeAtMost)
            buttons[i].assertHeightIsAtLeast(48.dp)
            buttons[i].assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun theChoiceRowHighlightsACircleAroundEachFace() {
        show { MoodChoiceRow(selected = 3, onSelect = {}, modifier = Modifier.width(360.dp)) }
        assertRoundHighlights(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton), 46)
    }

    @Test
    fun theQuickMoodSheetHighlightsACircleAroundEachFace() {
        show { QuickMoodSheet(onMood = {}, modifier = Modifier.width(360.dp)) }
        assertRoundHighlights(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton), 62)
    }

    @Test
    fun homesNowPromptHighlightsACircleAroundEachFace() {
        show {
            NowRow(TimelinePosition(hasAbove = false, hasBelow = false), onCheckIn = {}, Modifier.width(360.dp))
        }
        assertRoundHighlights(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button), 52)
    }
}
