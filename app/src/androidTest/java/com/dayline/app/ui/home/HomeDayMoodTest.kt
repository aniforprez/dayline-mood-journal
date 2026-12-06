package com.dayline.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** A long press on a day of the week strip opens the day-mood drawer; a tap still only selects the day. */
class HomeDayMoodTest {
    @get:Rule
    val rule = createComposeRule()

    // Thursday: Monday to Thursday are today or past, Friday to Sunday are future.
    private val monday = LocalDate.of(2026, 11, 30)
    private val tuesday = monday.plusDays(1)
    private val today = monday.plusDays(3)
    private val friday = monday.plusDays(4)

    private var overviews by mutableStateOf(
        (0..6L).map { i ->
            val date = monday.plusDays(i)
            when (date) {
                tuesday -> DayOverview(date, 1, 1, isExplicit = false, checkinMood = 1)
                else -> DayOverview(date, 0, null, isExplicit = false, isFuture = date > today)
            }
        },
    )

    private val setCalls = mutableListOf<Pair<LocalDate, Int>>()
    private val clearCalls = mutableListOf<LocalDate>()
    private val selections = mutableListOf<LocalDate>()
    private var futureToasts = 0

    private fun show() {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                HomeContent(
                    state = HomeUi(overviews, emptyList(), today),
                    confirmations = emptyFlow(),
                    pendingDeletions = emptyList(),
                    onSelectDay = { selections += it },
                    onCheckIn = {},
                    onUndo = {},
                    actions = TimelineActions(),
                    onUndoDelete = {},
                    onDismissDelete = {},
                    onSearch = {},
                    onSetDayMood = { date, level ->
                        setCalls += date to level
                        overviews =
                            overviews.map {
                                if (it.date == date) it.copy(moodLevel = level, isExplicit = true) else it
                            }
                    },
                    onClearDayMood = { date ->
                        clearCalls += date
                        overviews =
                            overviews.map {
                                if (it.date == date) it.copy(moodLevel = it.checkinMood, isExplicit = false) else it
                            }
                    },
                    onFutureDayLongPress = { futureToasts++ },
                )
            }
        }
    }

    private fun longPressDay(index: Int) = rule.onAllNodesWithTag("weekDay")[index].performTouchInput { longClick() }

    private fun setByHand(
        date: LocalDate,
        level: Int,
    ) {
        overviews =
            overviews.map { if (it.date == date) it.copy(moodLevel = level, isExplicit = true) else it }
    }

    @Test
    fun longPressOnAPastDayOpensTheDrawerWithItsDateAndWhereTheMoodComesFrom() {
        show()
        longPressDay(1)
        rule.onNodeWithTag("quickMoodSheet").assertIsDisplayed()
        rule.onNodeWithText("Tuesday, 1 December").assertIsDisplayed()
        rule
            .onNodeWithText("From its check-ins: Very low. Pick a face to set the day's mood yourself.")
            .assertIsDisplayed()
        rule.onAllNodesWithText("Use check-ins").assertCountEquals(0)
        assertTrue("a long press must not also select the day", selections.isEmpty())
    }

    @Test
    fun aDaySetByHandSaysSoAndOffersUseCheckins() {
        setByHand(tuesday, 3)
        show()
        longPressDay(1)
        rule.onNodeWithText("You set this day's mood. Its check-ins said Very low.").assertIsDisplayed()
        rule.onNodeWithText("Use check-ins").assertIsDisplayed()
        rule.onNodeWithContentDescription("Okay").assertIsSelected()
    }

    @Test
    fun aDaySetByHandWithoutCheckinsLeavesThePartOutAndTheDrawerOpensOnToday() {
        setByHand(today, 5)
        show()
        longPressDay(3)
        rule.onNodeWithText("Thursday, 3 December").assertIsDisplayed()
        rule.onNodeWithText("You set this day's mood.").assertIsDisplayed()
    }

    @Test
    fun aDayWithoutCheckinsJustInvitesAFace() {
        show()
        longPressDay(0)
        rule.onNodeWithText("Pick a face to set the day's mood yourself.").assertIsDisplayed()
    }

    @Test
    fun pickingAFaceSetsTheDayMoodClosesTheDrawerAndTheStripShowsIt() {
        show()
        longPressDay(0)
        rule.onNodeWithContentDescription("Good").performClick()
        rule.waitForIdle()
        assertEquals(listOf(monday to 4), setCalls)
        rule.onAllNodesWithTag("quickMoodSheet").assertCountEquals(0)
        rule
            .onAllNodesWithTag("weekDay")[0]
            .assert(
                SemanticsMatcher("describes a Good mood") {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> "Good mood" in d } == true
                },
            )
    }

    @Test
    fun useCheckinsClearsTheDayMoodAndCloses() {
        setByHand(tuesday, 3)
        show()
        longPressDay(1)
        rule.onNodeWithText("Use check-ins").performClick()
        rule.waitForIdle()
        assertEquals(listOf(tuesday), clearCalls)
        assertTrue(setCalls.isEmpty())
        rule.onAllNodesWithTag("quickMoodSheet").assertCountEquals(0)
    }

    @Test
    fun aTapStillOnlySelectsTheDay() {
        show()
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        assertEquals(listOf(tuesday), selections)
        rule.onAllNodesWithTag("quickMoodSheet").assertCountEquals(0)
    }

    @Test
    fun longPressOnAFutureDayOnlyShowsTheToast() {
        show()
        longPressDay(4)
        rule.waitForIdle()
        assertEquals(1, futureToasts)
        rule.onAllNodesWithTag("quickMoodSheet").assertCountEquals(0)
        assertTrue(selections.isEmpty())
        // A tap on a future day stays a no-op.
        rule.onAllNodesWithTag("weekDay")[4].performClick()
        assertTrue(selections.isEmpty())
        assertEquals(1, futureToasts)
        assertEquals(friday, overviews[4].date)
    }

    @Test
    fun theStripCellOffersASetDayMoodAction() {
        show()
        val cell = rule.onAllNodesWithTag("weekDay")[1]
        val actions = cell.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val action = actions.firstOrNull { it.label == "Set day mood" }
        assertTrue("actions: ${actions.map { it.label }}", action != null)
        rule.runOnUiThread { action?.action?.invoke() }
        rule.onNodeWithText("Tuesday, 1 December").assertIsDisplayed()
    }

    @Test
    fun aFutureDayHasNoSetDayMoodAction() {
        show()
        val actions =
            rule
                .onAllNodesWithTag("weekDay")[4]
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.CustomActions)
                .orEmpty()
        assertTrue(actions.none { it.label == "Set day mood" })
    }
}
