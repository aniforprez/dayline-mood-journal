package com.dayline.app.ui.day

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.dayline.app.data.DeletedEntry
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPaletteFor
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
import kotlin.math.abs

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
    fun theEmptyMessageIsCenteredInTheSpaceBelowTheMoodRowChips() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        val button = rule.onNodeWithTag("dayMoodChips").getUnclippedBoundsInRoot()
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
    fun theDayHasNoNowNodeAndOneMoodRowWithChangeAndCheckInChips() {
        show(ui(items = listOf(entry(1, "Went for a run."))))
        rule.onAllNodesWithTag("nowNode").assertCountEquals(0)
        rule.onNodeWithText("How are you feeling now?").assertDoesNotExist()
        rule.onNodeWithTag("dayMoodCard").assertIsDisplayed()
        rule.onNodeWithText("Change").assertIsDisplayed()
        rule.onNodeWithText("Check in").assertIsDisplayed()
        // The separate button and the separate counts line are gone.
        rule.onNodeWithText("Add check-in").assertDoesNotExist()
        rule.onAllNodesWithTag("daySummary").assertCountEquals(0)
    }

    @Test
    fun theMoodRowHoldsTheCountsInItsCaption() {
        val items =
            listOf(
                entry(1, "Went for a run.", LocalTime.of(8, 0), mood = 4),
                entry(2, "Lunch.", LocalTime.of(12, 0)),
                DayItem.MoodCheckinItem(3, 2, LocalTime.of(15, 0), null),
            )
        show(ui(items = items, mood = 2))
        val caption = "Low, auto · from last check-in · 2 entries · 2 check-ins"
        rule.onNodeWithTag("dayMoodCard").assertContentDescriptionContains(caption, substring = true)
    }

    @Test
    fun theMoodRowIsTintedWithTheDayMood() {
        show(ui(mood = 4), modifier = Modifier.size(360.dp, 640.dp))
        val band = rule.onNodeWithTag("dayMoodCard").getUnclippedBoundsInRoot()
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        // Inside the band's top padding, clear of the corner arc and of the face.
        val x = ((band.left.value + 24f) * density).toInt()
        val y = ((band.top.value + 3f) * density).toInt()
        val expected = moodPaletteFor(dark = false).of(4).soft
        val actual = image[x, y]
        val distance =
            abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
        assertTrue("expected $expected but was $actual", distance < 0.06f)
    }

    @Test
    fun theMoodRowShowsTheDayMoodAsADrawnFaceTheRowAlreadyNames() {
        show(ui(mood = 4), modifier = Modifier.size(360.dp, 640.dp))
        // The merged row says "Mood for the day: Good, ..."; its face adds no second "Good".
        rule.onAllNodesWithContentDescription("Good", useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag("dayMoodCard").assertContentDescriptionContains("Good", substring = true)
        rule.assertNoEmoji()
        val band = rule.onNodeWithTag("dayMoodCard").getUnclippedBoundsInRoot()
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        // The face sits after the band's 16dp padding; 7 of its 24 grid units left of centre is disc.
        val face = MoodLevels.of(4)!!.face
        val x = ((band.left.value + 16f + 5f / 24f * 40f) * density).toInt()
        val y = ((band.top.value + band.height.value / 2) * density).toInt()
        val actual = image[x, y]
        val distance =
            abs(face.disc.red - actual.red) + abs(face.disc.green - actual.green) + abs(face.disc.blue - actual.blue)
        assertTrue("expected ${face.disc} but was $actual", distance < 0.06f)
    }

    /** The header is one merged heading; its parts are looked up in the unmerged tree. */
    private fun headerText(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)

    @Test
    fun theHeaderIsASlimBackBarAboveTheDateLedHeader() {
        show(ui(), modifier = Modifier.size(360.dp, 640.dp))
        val back = rule.onNodeWithContentDescription("Back").assertIsDisplayed().getUnclippedBoundsInRoot()
        // 2026-11-23 is a Monday.
        val number = headerText("23").assertIsDisplayed().getUnclippedBoundsInRoot()
        headerText("Monday").assertIsDisplayed()
        headerText("November 2026").assertIsDisplayed()
        assertTrue("back bar is ${back.height} tall", back.height <= 48.dp)
        assertTrue(number.top >= back.bottom)
        // The date is shown as the number, weekday and month above, not as one long line.
        rule.onNodeWithText("Monday, November 23, 2026").assertDoesNotExist()
        rule.onNodeWithText("Monday, November 23, 2026", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theHeaderStillFitsAt320dpAndFontScale2AndScrollsWithTheList() {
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
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        val number = headerText("23").assertIsDisplayed().getUnclippedBoundsInRoot()
        val weekday = headerText("Monday").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(weekday.left >= number.right && weekday.right <= 320.dp)
        // Only the big number stops growing (64sp at 1.3 times); the weekday scales with the font (its 26sp line is
        // 31dp at 1.3 times and 45dp at 2 times, where Android's font scaling is not linear).
        assertTrue("number is ${number.height}", number.height <= 84.dp)
        assertTrue("weekday is ${weekday.height}", weekday.height >= 40.dp)
        // The date header is part of the list: scrolling the list moves it away.
        rule.onNodeWithTag("dayList").performScrollToNode(hasText("Long walk after lunch.", substring = true))
        val after = rule.onAllNodesWithText("23", useUnmergedTree = true).fetchSemanticsNodes()
        val moved = after.isEmpty() || headerText("23").getUnclippedBoundsInRoot().top < number.top
        assertTrue("the header stayed put", moved)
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
    fun theMoodRowAndItsChipsHaveTouchTargetsOfAtLeast48dp() {
        show()
        rule.onNodeWithTag("dayMoodCard").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Change").assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithText("Check in").assertTouchHeightIsEqualTo(48.dp)
    }

    @Test
    fun theMoodPickerOffersFiveMoodsAndUseLatest() {
        val set = mutableListOf<Int>()
        var cleared = 0
        show(actions = DayActions(onSetDayMood = { set += it }, onClearDayMood = { cleared++ }))

        rule.onNodeWithText("Change").performClick()
        moodNames.forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed().assertHeightIsAtLeast(48.dp) }
        rule.onNodeWithContentDescription("Great").performClick()
        assertEquals(listOf(5), set)

        rule.onNodeWithText("Change").performClick()
        rule.onNodeWithText("Use latest check-in").performClick()
        assertEquals(1, cleared)
        rule.onNodeWithText("Use latest check-in").assertDoesNotExist()
    }

    @Test
    fun addingACheckinNeedsAMoodAndUsesNowUntilATimeIsPicked() {
        val added = mutableListOf<Pair<Int, LocalTime?>>()
        show(actions = DayActions(onAddCheckin = { level, time -> added += level to time }))

        rule.onNodeWithText("Check in").performClick()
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
