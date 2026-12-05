package com.dayline.app.ui.day

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * What a long press does (it asks first, in a dialog) and how the rows of the timeline move when an item comes or
 * goes (they slide and fade; they never jump). Real [timelineItems] in a lazy list.
 */
class TimelineMotionAndConfirmTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private var items by mutableStateOf<List<DayItem>>(emptyList())
    private val deleted = mutableListOf<DayItem>()

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime,
    ): DayItem = DayItem.EntryItem(EntryEntity(id, today, time, text, Instant.EPOCH, Instant.EPOCH), null)

    private fun checkin(
        id: Long,
        level: Int,
        time: LocalTime,
    ): DayItem = DayItem.MoodCheckinItem(id, level, time, null)

    private fun show() {
        rule.setContent { Content() }
    }

    @Composable
    private fun Content() {
        DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
            val timeFormat = rememberTimeFormatter()
            LazyColumn(Modifier.height(LIST_HEIGHT)) {
                timelineItems(items, timeFormat, TimelineActions(onDelete = { deleted += it }))
            }
        }
    }

    @Test
    fun theQuestionSurvivesARotationForAnEntryAndForACheckin() {
        items = listOf(entry(1, "Asked about.", LocalTime.of(8, 0)), checkin(3, 4, LocalTime.of(7, 0)))
        val tester = StateRestorationTester(rule)
        tester.setContent { Content() }

        rule.onNodeWithText("Asked about.").performTouchInput { longClick() }
        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()

        rule.onNodeWithTag("timelineCheckin").performTouchInput { longClick() }
        rule.onNodeWithText("Delete this check-in?").assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Delete this check-in?").assertIsDisplayed()
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun longPressingAnEntryAsksBeforeDeletingAndNamesWhatWouldGo() {
        items = listOf(entry(1, "Walked to the river.\nSecond line.", LocalTime.of(19, 50)))
        show()
        rule.onNodeWithText("Walked to the river.\nSecond line.").performTouchInput { longClick() }

        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        rule.onNodeWithText("7:50 PM · Walked to the river.", substring = true).assertIsDisplayed()
        assertTrue("nothing is deleted before the answer", deleted.isEmpty())
        // A dialog, not a dropdown: Delete and Cancel are the two answers.
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(items[0]), deleted)
        rule.onNodeWithText("Delete this entry?").assertDoesNotExist()
    }

    @Test
    fun cancellingTheQuestionDeletesNothing() {
        items = listOf(entry(1, "Keep me.", LocalTime.of(8, 0)))
        show()
        rule.onNodeWithText("Keep me.").performTouchInput { longClick() }
        rule.onNodeWithText("Cancel").performClick()
        assertTrue(deleted.isEmpty())
        rule.onNodeWithText("Delete this entry?").assertDoesNotExist()
    }

    @Test
    fun aCheckinIsAskedAboutWithItsFaceAndTime() {
        items = listOf(checkin(3, 4, LocalTime.of(7, 0)))
        show()
        rule.onNodeWithTag("timelineCheckin").performTouchInput { longClick() }

        rule.onNodeWithText("Delete this check-in?").assertIsDisplayed()
        // The question names the mood in words (no emoji since Task 14a).
        rule.onNode(hasText("Good check-in at 7:00 AM", substring = true)).assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(items[0]), deleted)
    }

    @Test
    fun theAccessibilityActionAsksToo() {
        items = listOf(checkin(3, 4, LocalTime.of(7, 0)))
        show()
        val node = rule.onNodeWithTag("timelineCheckin").onChild().fetchSemanticsNode()
        val delete = node.config[SemanticsActions.CustomActions].first { it.label == "Delete" }
        rule.runOnUiThread { delete.action() }
        rule.onNodeWithText("Delete this check-in?").assertIsDisplayed()
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun aNewRowSlidesTheRowsBelowIntoPlaceInsteadOfJumping() {
        items = listOf(entry(1, "First.", LocalTime.of(8, 0)), entry(2, "Second.", LocalTime.of(9, 0)))
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val before = top("Second.")

        rule.runOnUiThread { items = listOf(checkin(9, 3, LocalTime.of(7, 0))) + items }
        val seen = mutableListOf<Float>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { top("Second.") }.getOrNull()?.let { seen += it }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val after = top("Second.")

        assertTrue("the row moved down: $before to $after", after > before)
        val between = seen.filter { it > before + 1f && it < after - 1f }
        assertTrue("it slid through places in between, not one jump: $seen", between.isNotEmpty())
    }

    @Test
    fun aRemovedRowFadesOutWhileTheRowsBelowSlideUp() {
        items = listOf(entry(1, "First.", LocalTime.of(8, 0)), entry(2, "Second.", LocalTime.of(9, 0)))
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val before = top("Second.")

        rule.runOnUiThread { items = items.drop(1) }
        val seen = mutableListOf<Float>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { top("Second.") }.getOrNull()?.let { seen += it }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val after = top("Second.")

        assertTrue("the row moved up: $before to $after", after < before)
        assertTrue("it slid up through places in between: $seen", seen.any { it < before - 1f && it > after + 1f })
        assertEquals(1, rule.onAllNodesWithTag("timelineEntry").fetchSemanticsNodes().size)
    }

    private fun top(text: String): Float =
        rule
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .boundsInRoot.top

    private companion object {
        val LIST_HEIGHT = 600.dp
        const val FRAMES = 40
    }
}
