package com.dayline.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Home shows one day of the week at a time: swipes, strip taps and the accessibility actions change it in place. */
class HomeDaySwipeTest {
    @get:Rule
    val rule = createComposeRule()

    // Mon 23 to Sun 29 November 2026; today is the Wednesday.
    private val monday = LocalDate.of(2026, 11, 23)
    private val tuesday = monday.plusDays(1)
    private val today = monday.plusDays(2)

    private val prompt = "How are you feeling now?"

    private fun entry(
        id: Long,
        date: LocalDate,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, date, time, text, Instant.EPOCH, Instant.EPOCH), null)

    /** Monday is empty, Tuesday and today have an entry each. */
    private var days: Map<LocalDate, List<DayItem>> =
        mapOf(
            tuesday to listOf(entry(2, tuesday, "Tuesday lunch")),
            today to listOf(entry(1, today, "Morning walk")),
        )

    /** What the view model holds: the selected day, which only [HomeContent]'s callback changes. */
    private var selected by mutableStateOf(today)
    private val selections = mutableListOf<LocalDate>()

    private fun state(): HomeUi =
        HomeUi(
            week =
                (0..6L).map { i ->
                    val date = monday.plusDays(i)
                    DayOverview(date, days[date].orEmpty().size, null, isExplicit = false, isFuture = date > today)
                },
            items = days[selected].orEmpty(),
            todayDate = today,
            selectedDate = selected,
        )

    private fun show(
        start: LocalDate = today,
        animations: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        selected = start
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(
                    LocalAnimationsEnabled provides { animations },
                    LocalLayoutDirection provides direction,
                ) {
                    HomeContent(
                        state = state(),
                        confirmations = emptyFlow(),
                        pendingDeletions = emptyList(),
                        onSelectDay = {
                            selections += it
                            selected = it
                        },
                        onCheckIn = {},
                        onUndo = {},
                        actions = TimelineActions(),
                        onUndoDelete = {},
                        onDismissDelete = {},
                        onSearch = {},
                        modifier = Modifier.size(360.dp, 640.dp),
                    )
                }
            }
        }
    }

    /** The header is one merged heading; its parts are looked up in the unmerged tree. */
    private fun headerText(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)

    private fun swipeDay(right: Boolean) {
        rule.onNodeWithTag("homeDay").performTouchInput { if (right) swipeRight() else swipeLeft() }
        rule.waitForIdle()
    }

    @Test
    fun aSwipeRightShowsYesterdayInPlace() {
        show()
        headerText("Wednesday").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()

        swipeDay(right = true)

        assertEquals(listOf(tuesday), selections)
        headerText("24").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertDoesNotExist()
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()
        rule.onAllNodesWithTag("weekDay")[2].assertIsNotSelected()
    }

    @Test
    fun aSwipeLeftOnTodayDoesNothing() {
        show()
        swipeDay(right = false)
        assertTrue(selections.isEmpty())
        headerText("Wednesday").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
    }

    @Test
    fun aSwipeRightOnTheFirstDayOfTheWeekDoesNothingAndASwipeLeftGoesForward() {
        show(start = monday)
        swipeDay(right = true)
        assertTrue(selections.isEmpty())
        swipeDay(right = false)
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
    }

    @Test
    fun rightToLeftTheSwipesAreMirrored() {
        show(direction = LayoutDirection.Rtl)
        swipeDay(right = true)
        assertTrue("a swipe right is towards today", selections.isEmpty())
        swipeDay(right = false)
        assertEquals(listOf(tuesday), selections)
    }

    @Test
    fun tappingAPastDayInTheStripSelectsIt() {
        show()
        rule.onAllNodesWithTag("weekDay")[2].assertIsSelected()
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        assertEquals(listOf(monday), selections)
        rule.onAllNodesWithTag("weekDay")[0].assertIsSelected()
        headerText("Monday").assertIsDisplayed()
        // Tapping today, always in the strip, comes back.
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        assertEquals(listOf(monday, today), selections)
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
    }

    @Test
    fun theNowPromptIsOnTodayOnlyAndAnEmptyPastDaySaysNothingOnThisDay() {
        show()
        rule.onNodeWithText(prompt).assertIsDisplayed()

        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText(prompt).assertDoesNotExist()

        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        rule.onNodeWithText("Nothing yet today").assertDoesNotExist()
        rule.onNodeWithText(prompt).assertDoesNotExist()

        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        rule.onNodeWithText(prompt).assertIsDisplayed()
    }

    private fun dayActions(): List<CustomAccessibilityAction> =
        rule
            .onNodeWithTag("homeDay")
            .fetchSemanticsNode()
            .config
            .getOrElse(SemanticsActions.CustomActions) { emptyList() }

    private fun performDayAction(label: String) {
        val action = dayActions().first { it.label == label }
        rule.runOnUiThread { action.action() }
        rule.waitForIdle()
    }

    @Test
    fun previousAndNextDayAreAccessibilityActionsWithinTheWeekUpToToday() {
        show()
        assertEquals(listOf("Previous day"), dayActions().map { it.label })

        performDayAction("Previous day")
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        assertEquals(listOf("Previous day", "Next day"), dayActions().map { it.label })

        performDayAction("Previous day")
        assertEquals(listOf("Next day"), dayActions().map { it.label })

        performDayAction("Next day")
        performDayAction("Next day")
        assertEquals(listOf(tuesday, monday, tuesday, today), selections)
        rule.onNodeWithText(prompt).assertIsDisplayed()
    }

    /** "Tuesday, November 24, 2026 timeline": what TalkBack reads when it lands on the day's region. */
    private fun timelineLabel(date: LocalDate) =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()).format(date) + " timeline"

    @Test
    fun theTimelineRegionHasADayLabelSoTalkBackCanFocusItAndItsChildrenStaySeparate() {
        show(start = tuesday)
        val region = rule.onNodeWithTag("homeDay")
        region.assertContentDescriptionEquals(timelineLabel(tuesday))
        assertEquals(listOf("Previous day", "Next day"), dayActions().map { it.label })
        // Not merged: each card stays its own focus stop.
        assertFalse(region.fetchSemanticsNode().config.isMergingSemanticsOfDescendants)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()

        performDayAction("Previous day")
        region.assertContentDescriptionEquals(timelineLabel(monday))
        performDayAction("Next day")
        region.assertContentDescriptionEquals(timelineLabel(tuesday))
        assertEquals(listOf(monday, tuesday), selections)
    }

    @Test
    fun scrollingALongDayUpAndDownNeverChangesTheDay() {
        days = mapOf(tuesday to (1..12L).map { entry(it, tuesday, "Entry $it", LocalTime.of(6 + it.toInt(), 0)) })
        show(start = tuesday)
        val list = rule.onNodeWithTag("homeList")
        list.performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithText("Entry 1").assertIsDisplayed()
        list.performTouchInput { swipeUp() }
        rule.waitForIdle()
        // A thumb is never straight: up and a little sideways is still a scroll.
        list.performTouchInput { swipe(center, center.copy(x = center.x + 60f, y = center.y - 500f), 300) }
        list.performTouchInput { swipe(center, center.copy(x = center.x - 60f, y = center.y + 500f), 300) }
        rule.waitForIdle()
        assertTrue(selections.isEmpty())
        headerText("Tuesday").assertIsDisplayed()
    }

    @Test
    fun theDayCrossfadesInPlace() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(Motion.PAGE_MILLIS / 2L)
        // Half way, both days are there, one fading out and the other in, in the same place.
        assertEquals(1, rule.onAllNodesWithText("Morning walk").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("Tuesday lunch").fetchSemanticsNodes().size)
        val outgoing = rule.onNodeWithText("Morning walk").fetchSemanticsNode().boundsInRoot
        val incoming = rule.onNodeWithText("Tuesday lunch").fetchSemanticsNode().boundsInRoot
        assertEquals(outgoing.left, incoming.left, 1f)
        rule.mainClock.advanceTimeBy(Motion.PAGE_MILLIS.toLong())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Morning walk").assertDoesNotExist()
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
    }

    @Test
    fun withAnimationsOffTheDayChangesAtOnce() {
        show(animations = false)
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.mainClock.advanceTimeByFrame()
        assertFalse(rule.onAllNodesWithText("Morning walk").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
    }
}
