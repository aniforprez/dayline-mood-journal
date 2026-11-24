package com.dayline.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class HomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val moodNames = listOf("Very low", "Low", "Okay", "Good", "Great")

    private fun week(
        counts: List<Int> = List(7) { 0 },
        moods: List<Int?> = List(7) { null },
    ): List<DayOverview> =
        counts.mapIndexed { i, count ->
            DayOverview(today.minusDays(6L - i), count, moods[i], isExplicit = false)
        }

    private fun entry(
        id: Long,
        text: String,
    ) = EntryEntity(id, today, LocalTime.of(8, 10), text, Instant.EPOCH, Instant.EPOCH)

    private fun ui(
        week: List<DayOverview> = week(),
        entries: List<EntryEntity> = emptyList(),
        mood: Int? = null,
        explicit: Boolean = false,
    ) = HomeUi(week, entries, mood, explicit, today)

    private fun show(
        state: HomeUi = ui(),
        confirmations: Flow<CheckInConfirmation> = emptyFlow(),
        onDayClick: (LocalDate) -> Unit = {},
        onCheckIn: (Int) -> Unit = {},
        onUndo: (Long) -> Unit = {},
        modifier: Modifier = Modifier,
    ) {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                HomeContent(state, confirmations, onDayClick, onCheckIn, onUndo, modifier)
            }
        }
    }

    @Test
    fun stripShowsSevenDays() {
        show()
        rule.onAllNodesWithTag("weekDay").assertCountEquals(7)
    }

    private fun assertStripDaysAtLeast48dpAtWidth(width: Int) {
        show(ui(week = week(counts = List(7) { 3 })), modifier = Modifier.size(width.dp, 640.dp))
        val days = rule.onAllNodesWithTag("weekDay")
        days.assertCountEquals(7)
        repeat(7) { days[it].assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp) }
        days[6].assertIsDisplayed() // today is visible without scrolling
        val strip = rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot()
        assertTrue(days[6].getUnclippedBoundsInRoot().right <= strip.right + 0.5.dp)

        // The painted highlight is inset 4dp inside the tap target, so it never touches the screen edge.
        val cell = days[6].getUnclippedBoundsInRoot()
        val highlights = rule.onAllNodes(hasTestTag("dayHighlight"), useUnmergedTree = true)
        val highlight = highlights[6].getUnclippedBoundsInRoot()
        assertEquals(4f, (highlight.left - cell.left).value, 0.5f)
        assertEquals(4f, (cell.right - highlight.right).value, 0.5f)
        assertTrue(strip.right - highlight.right >= 3.5.dp)
        // Three pips still fit inside it.
        val pips = rule.onAllNodes(hasTestTag("pip"), useUnmergedTree = true)
        repeat(3) {
            val pip = pips[18 + it].getUnclippedBoundsInRoot()
            assertTrue(pip.left >= highlight.left && pip.right <= highlight.right)
        }
    }

    @Test
    fun moodLineKeepsA48dpTouchHeight() {
        show()
        rule.onNodeWithText("No mood yet today").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun stripDaysAreAtLeast48dpWideAt320dp() = assertStripDaysAtLeast48dpAtWidth(320)

    @Test
    fun stripDaysAreAtLeast48dpWideAt360dp() = assertStripDaysAtLeast48dpAtWidth(360)

    @Test
    fun stripScrollsHorizontallyWhenSevenTargetsDoNotFit() {
        show(modifier = Modifier.size(320.dp, 640.dp))
        val strip = rule.onNodeWithTag("weekStrip")
        val first = rule.onAllNodesWithTag("weekDay")[0]
        val today = rule.onAllNodesWithTag("weekDay")[6]
        // Opens scrolled to today: the first day is off the left edge and today ends 12dp (the end padding,
        // part of the scrolled content) short of the right edge.
        assertTrue(first.getUnclippedBoundsInRoot().left < strip.getUnclippedBoundsInRoot().left)
        assertEquals(12f, (strip.getUnclippedBoundsInRoot().right - today.getUnclippedBoundsInRoot().right).value, 0.5f)
        strip.performTouchInput { swipeRight() }
        rule.waitForIdle()
        // Scrolled back to the start: the first day is 12dp in, so the padding scrolls with the content.
        assertEquals(12f, (first.getUnclippedBoundsInRoot().left - strip.getUnclippedBoundsInRoot().left).value, 0.5f)
    }

    @Test
    fun at360dpTheStripFitsWithoutScrollingAnd12dpPaddingEitherSide() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        val strip = rule.onNodeWithTag("weekStrip")
        val first = rule.onAllNodesWithTag("weekDay")[0]
        val last = rule.onAllNodesWithTag("weekDay")[6]

        fun insets() =
            strip.getUnclippedBoundsInRoot().let { s ->
                (first.getUnclippedBoundsInRoot().left - s.left).value to
                    (s.right - last.getUnclippedBoundsInRoot().right).value
            }
        assertEquals(12f, insets().first, 0.5f)
        assertEquals(12f, insets().second, 0.5f)
        repeat(7) { rule.onAllNodesWithTag("weekDay")[it].assertWidthIsAtLeast(48.dp) }
        strip.performTouchInput { swipeLeft() }
        strip.performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(12f, insets().first, 0.5f) // nothing scrolled
        assertEquals(12f, insets().second, 0.5f)
    }

    private fun assertStripFitsAt360dpWithDensity(density: Float) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    HomeContent(ui(), emptyFlow(), {}, {}, {}, Modifier.size(360.dp, 640.dp))
                }
            }
        }
        val strip = rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot()
        val first = rule.onAllNodesWithTag("weekDay")[0].getUnclippedBoundsInRoot()
        assertEquals("density $density", 12f, (first.left - strip.left).value, 0.5f)
        repeat(7) { rule.onAllNodesWithTag("weekDay")[it].assertWidthIsAtLeast(48.dp) }
    }

    @Test
    fun at360dpTheStripStillFitsAtDensity1_75() = assertStripFitsAt360dpWithDensity(1.75f)

    @Test
    fun at360dpTheStripStillFitsAtDensity2_625() = assertStripFitsAt360dpWithDensity(2.625f)

    @Test
    fun at360dpTheStripStillFitsAtDensity2_75() = assertStripFitsAt360dpWithDensity(2.75f)

    @Test
    fun at360dpTheStripStillFitsAtDensity3_0() = assertStripFitsAt360dpWithDensity(3.0f)

    @Test
    fun tappingADayEmitsItsDate() {
        val emitted = mutableListOf<LocalDate>()
        show(onDayClick = { emitted += it })
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        assertEquals(listOf(today.minusDays(4)), emitted)
    }

    @Test
    fun everyStripDayDescribesItsDateMoodAndEntryCount() {
        show(ui(week = week(counts = listOf(0, 1, 2, 3, 4, 5, 2), moods = listOf(null, 1, 2, 3, 4, 5, 4))))
        val days = rule.onAllNodesWithTag("weekDay")
        days[6].assert(hasContentDescription("Today, ", substring = true))
        days[6].assert(hasContentDescription("Good mood, 2 entries", substring = true))
        days[1].assert(hasContentDescription("Very low mood, 1 entry", substring = true))
        days[0].assert(hasContentDescription("no mood, 0 entries", substring = true))
    }

    @Test
    fun pipsArePerEntryCappedAtThreeWithAFaintOneForEmptyDays() {
        show(ui(week = week(counts = listOf(0, 1, 2, 3, 4, 5, 10))))
        rule
            .onAllNodes(hasTestTag("pip"), useUnmergedTree = true)
            .assertCountEquals(1 + 1 + 2 + 3 + 3 + 3 + 3)
    }

    @Test
    fun emptyStateShowsWhenThereAreNoEntriesAndNoMood() {
        show()
        rule.onNodeWithText("No entries yet today").assertIsDisplayed()
        rule.onNodeWithText("No mood yet today").assertIsDisplayed()
    }

    @Test
    fun entriesReplaceTheEmptyState() {
        show(ui(entries = listOf(entry(1, "Slept well."))))
        rule.onNodeWithText("Slept well.").assertIsDisplayed()
        rule.onAllNodesWithTag("emptyState").assertCountEquals(0)
    }

    @Test
    fun dayMoodLineSaysWhoSetIt() {
        show(ui(mood = 3, explicit = true))
        rule.onNodeWithText("Today: 😐 · set by you").assertIsDisplayed()
    }

    @Test
    fun dayMoodLineFollowsTheLatestCheckinWhenNotSet() {
        val emitted = mutableListOf<LocalDate>()
        show(ui(mood = 5, explicit = false), onDayClick = { emitted += it })
        rule.onNodeWithText("Today: 🤩 · latest check-in").performClick()
        assertEquals(listOf(today), emitted)
    }

    @Test
    fun moodRowHasFiveLabelledButtonsOfAtLeast48dp() {
        show()
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun tappingAMoodShowsTheConfirmationWithUndoAndSelectsNothing() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        val undone = mutableListOf<Long>()
        show(
            confirmations = confirmations,
            onCheckIn = { level -> confirmations.tryEmit(CheckInConfirmation(41, level, LocalTime.of(20, 0))) },
            onUndo = { undone += it },
        )

        rule.onNodeWithContentDescription("Check in: Great").performClick()

        rule.onNodeWithText("Checked in 🤩 at", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        }

        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(listOf(41L), undone)
    }

    @Test
    fun aNewerConfirmationReplacesTheOlderAndUndoRefersToItsOwnCheckin() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        val undone = mutableListOf<Long>()
        var next = 1L
        show(
            confirmations = confirmations,
            onCheckIn = { level -> confirmations.tryEmit(CheckInConfirmation(next++, level, LocalTime.of(20, 0))) },
            onUndo = { undone += it },
        )

        rule.onNodeWithContentDescription("Check in: Okay").performClick()
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        rule.onNodeWithText("Checked in 🙂 at", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()

        assertEquals(listOf(2L), undone)
    }

    @Test
    fun layoutScrollsAtTheLargestFontOnANarrowPhone() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    HomeContent(
                        state = ui(entries = listOf(entry(1, "Long walk after lunch. ".repeat(6)))),
                        confirmations = emptyFlow(),
                        onDayClick = {},
                        onCheckIn = {},
                        onUndo = {},
                        modifier = Modifier.size(320.dp, 480.dp),
                    )
                }
            }
        }
        rule.onAllNodesWithTag("weekDay").assertCountEquals(7)
        val list = rule.onNodeWithTag("homeList")
        list.performScrollToNode(hasContentDescription("Check in: Great"))
        rule.onNodeWithContentDescription("Check in: Great").assertIsDisplayed()
        list.performScrollToNode(hasText("Long walk after lunch.", substring = true))
        rule.onNodeWithText("Long walk after lunch.", substring = true).assertIsDisplayed()
    }
}
