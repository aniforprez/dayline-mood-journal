package com.dayline.app.ui.day

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dayline.app.data.DeletedEntry
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class DayScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private val moodNames = listOf("Very low", "Low", "Okay", "Good", "Great")

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
        mood: Int? = null,
    ) = DayItem.EntryItem(EntryEntity(id, today, time, text, Instant.EPOCH, Instant.EPOCH), mood)

    private fun ui(
        items: List<DayItem> = emptyList(),
        mood: Int? = null,
        explicit: Boolean = false,
        loaded: Boolean = true,
    ) = DayUi(today, mood, explicit, items, loaded)

    private fun show(
        state: DayUi = ui(),
        actions: DayActions = DayActions(),
        refusals: Flow<Unit> = emptyFlow(),
        modifier: Modifier = Modifier,
    ) {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                DayContent(state, pending, refusals, actions, clock, modifier)
            }
        }
    }

    private val deletedEntry =
        DeletedItem.Entry(DeletedEntry(entry(1, "x").entry, checkinId = null))
    private val deletedCheckin = DeletedItem.Checkin(MoodCheckinEntity(2, today, LocalTime.of(9, 0), 3))

    /** What the view model holds: read by the screen, changed by Undo and by a snackbar timing out. */
    private var pending by mutableStateOf(emptyList<DeletedItem>())

    @Test
    fun aRefusedCheckinSaysSo() {
        val refusals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        show(refusals = refusals)
        refusals.tryEmit(Unit)
        rule.onNodeWithText("No check-in added: that time is in the future").assertIsDisplayed()
    }

    @Test
    fun eachPendingDeletionKeepsItsOwnUndoAndTheyShowInTurn() {
        val undone = mutableListOf<DeletedItem>()
        pending = listOf(deletedEntry, deletedCheckin)
        show(
            actions =
                DayActions(
                    onUndoDelete = {
                        undone += it
                        pending = pending - it
                    },
                ),
        )
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil { undone.size == 1 }
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(listOf(deletedEntry, deletedCheckin), undone)
    }

    @Test
    fun leavingTheScreenKeepsPendingUndosAndComingBackOffersThemAgain() {
        val dismissed = mutableListOf<DeletedItem>()
        var visible by mutableStateOf(true)
        pending = listOf(deletedEntry)
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                if (visible) {
                    DayContent(ui(), pending, emptyFlow(), DayActions(onDismissDelete = { dismissed += it }), clock)
                }
            }
        }
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        visible = false
        rule.waitForIdle()
        visible = true
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        assertEquals(emptyList<DeletedItem>(), dismissed)
    }

    @Test
    fun aSnackbarThatTimesOutDismissesItsDeletion() {
        val dismissed = mutableListOf<DeletedItem>()
        pending = listOf(deletedEntry)
        show(
            actions =
                DayActions(
                    onDismissDelete = {
                        dismissed += it
                        pending = pending - it
                    },
                ),
        )
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(11_000)
        rule.waitForIdle()
        assertEquals(listOf<DeletedItem>(deletedEntry), dismissed)
    }

    @Test
    fun anEmptyDayShowsTheEmptyState() {
        show()
        rule.onNodeWithTag("emptyDay").assertIsDisplayed()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
    }

    @Test
    fun theEmptyMessageIsCenteredInTheSpaceBelowTheAddCheckinButton() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        val button = rule.onNodeWithText("Add check-in").getUnclippedBoundsInRoot()
        val list = rule.onNodeWithTag("dayList").getUnclippedBoundsInRoot()
        val message = rule.onNodeWithTag("emptyDay").getUnclippedBoundsInRoot()
        // The list keeps 96dp clear below for the + button.
        val middle = (button.bottom + list.bottom - 96.dp) / 2
        assertEquals(middle.value, ((message.top + message.bottom) / 2).value, 1.5f)
        assertEquals(180f, ((message.left + message.right) / 2).value, 1f)
    }

    @Test
    fun theEmptyMessageIsReachableAndUnclippedAtFontScale2() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    DayContent(ui(), emptyList(), emptyFlow(), DayActions(), clock, Modifier.size(320.dp, 480.dp))
                }
            }
        }
        val list = rule.onNodeWithTag("dayList")
        list.performScrollToNode(hasText("Nothing on this day"))
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        list.performScrollToNode(hasText("Tap + to write", substring = true))
        rule.onNodeWithText("Tap + to write", substring = true).assertIsDisplayed()
    }

    @Test
    fun theDayHasNoNowNodeAndKeepsItsMoodCardAndAddCheckin() {
        show(ui(items = listOf(entry(1, "Went for a run."))))
        rule.onAllNodesWithTag("nowNode").assertCountEquals(0)
        rule.onNodeWithText("How are you feeling now?").assertDoesNotExist()
        rule.onNodeWithTag("dayMoodCard").assertIsDisplayed()
        rule.onNodeWithText("Add check-in").assertIsDisplayed()
    }

    @Test
    fun theDayShowsItsItemsInTheGivenOrderAndOpensAtTheTop() {
        val items = (12 downTo 1).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        show(ui(items = items), modifier = Modifier.size(360.dp, 640.dp))
        rule.onNodeWithTag("dayMoodCard").assertIsDisplayed()
        rule.onNodeWithText("Entry 12").assertIsDisplayed()
        val first = rule.onNodeWithText("Entry 12").getUnclippedBoundsInRoot().top
        val second = rule.onNodeWithText("Entry 11").getUnclippedBoundsInRoot().top
        assertTrue(first < second)
    }

    @Test
    fun theEmptyStateDoesNotFlashBeforeTheDayHasLoaded() {
        show(ui(loaded = false))
        rule.onAllNodesWithTag("emptyDay").assertCountEquals(0)
    }

    @Test
    fun theMoodCardSaysWhetherTheMoodIsAutomaticOrSet() {
        show(ui(mood = 4))
        val card = rule.onNodeWithTag("dayMoodCard")
        card.assertContentDescriptionContains("Good, auto · from last check-in", substring = true)
    }

    @Test
    fun theMoodCardSaysSetForTheDayWhenExplicit() {
        show(ui(mood = 2, explicit = true))
        rule.onNodeWithTag("dayMoodCard").assertContentDescriptionContains("Low, set for the day", substring = true)
    }

    @Test
    fun theMoodCardHasATouchTargetOfAtLeast48dp() {
        show()
        rule.onNodeWithTag("dayMoodCard").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun theMoodPickerOffersFiveMoodsAndUseLatest() {
        val set = mutableListOf<Int>()
        var cleared = 0
        show(actions = DayActions(onSetDayMood = { set += it }, onClearDayMood = { cleared++ }))

        rule.onNodeWithTag("dayMoodCard").performClick()
        moodNames.forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp) }
        rule.onNodeWithContentDescription("Great").performClick()
        assertEquals(listOf(5), set)

        rule.onNodeWithTag("dayMoodCard").performClick()
        rule.onNodeWithText("Use latest check-in").performClick()
        assertEquals(1, cleared)
        rule.onNodeWithText("Use latest check-in").assertDoesNotExist()
    }

    @Test
    fun addingACheckinNeedsAMoodAndUsesNowUntilATimeIsPicked() {
        val added = mutableListOf<Pair<Int, LocalTime?>>()
        show(actions = DayActions(onAddCheckin = { level, time -> added += level to time }))

        rule.onNodeWithText("Add check-in").performClick()
        rule.onNodeWithText("Add").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Good").performClick()
        rule.onNodeWithText("Add").assertIsEnabled().performClick()

        // No picked time: the view model uses the full-precision now, not a truncated minute.
        assertEquals(listOf<Pair<Int, LocalTime?>>(4 to null), added)
    }

    @Test
    fun theNewEntryButtonAndBackAreWired() {
        var newEntry = 0
        var back = 0
        show(actions = DayActions(onBack = { back++ }, onNewEntry = { newEntry++ }))
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, newEntry)
        assertEquals(1, back)
    }

    @Test
    fun entriesAreInTheTimelineAndOpenOnTap() {
        val opened = mutableListOf<Long>()
        show(ui(items = listOf(entry(9, "Went for a run."))), DayActions(timeline = TimelineActions({ opened += it })))
        rule.onAllNodesWithTag("emptyDay").assertCountEquals(0)
        rule.onNodeWithText("Went for a run.").performClick()
        assertEquals(listOf(9L), opened)
    }

    @Test
    fun layoutScrollsAtTheLargestFontOnANarrowPhone() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    DayContent(
                        state = ui(items = listOf(entry(1, "Long walk after lunch. ".repeat(10))), mood = 3),
                        pendingDeletions = emptyList(),
                        refusals = emptyFlow(),
                        actions = DayActions(),
                        clock = clock,
                        modifier = Modifier.size(320.dp, 480.dp),
                    )
                }
            }
        }
        rule.onNodeWithTag("dayList").performScrollToNode(hasText("Long walk after lunch.", substring = true))
        rule.onNodeWithText("Long walk after lunch.", substring = true).assertIsDisplayed()
    }
}
