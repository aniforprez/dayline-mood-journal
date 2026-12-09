package com.dayline.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.data.CheckinChoice
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

class EditorScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)

    private var ui by mutableStateOf(newUi())
    private var closed = 0
    private var discarded = 0
    private var saved = 0
    private var choice: CheckinChoice? = null

    private fun newUi(
        text: String = "",
        hasChanges: Boolean = false,
        status: EditorStatus = EditorStatus.READY,
        options: List<CheckinOption> = emptyList(),
        choice: CheckinChoice = CheckinChoice.None,
        saveFailed: Boolean = false,
        saveInFuture: Boolean = false,
        saving: Boolean = false,
        date: LocalDate = today,
        isNew: Boolean = true,
        linkedMood: CheckinOption? = null,
    ) = EditorUi(
        status = status,
        linkedMood = linkedMood,
        isNew = isNew,
        date = date,
        time = LocalTime.of(20, 0),
        text = text,
        choice = choice,
        options = options,
        hasChanges = hasChanges,
        saving = saving,
        saveFailed = saveFailed,
        saveInFuture = saveInFuture,
    )

    private var clock: Clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    private fun show() {
        val actions =
            EditorActions(
                onTextChange = { ui = ui.copy(text = it, hasChanges = it.isNotEmpty()) },
                onChoiceChange = { choice = it },
                onClearMood = { ui = ui.copy(moodCleared = true, choice = CheckinChoice.None, hasChanges = true) },
                onUndoClearMood = {
                    ui = ui.copy(moodCleared = false, choice = CheckinChoice.Attach(LINKED.id), hasChanges = false)
                },
                onSave = { saved++ },
                onDiscard = { discarded++ },
                onClose = { closed++ },
            )
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { EditorContent(ui, actions, clock) }
        }
    }

    private fun systemBack() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun saveIsDisabledUntilThereIsNonBlankTextAndAChange() {
        show()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithTag("entryText").performTextInput("Hello")
        val save = rule.onNodeWithText("Save")
        save.assertIsEnabled().assertHeightIsAtLeast(48.dp)
        save.performClick()
        assertEquals(1, saved)
    }

    @Test
    fun theTextBoxIsASoftCardWhosePlaceholderAndLabelAskWhatsGoingOn() {
        show()
        val field = rule.onNodeWithTag("entryText")
        field.assertHeightIsAtLeast(200.dp)
        // The accessible label stays; the visible hint is a placeholder that goes once there is text.
        rule.onNodeWithContentDescription("What's going on?", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("What's going on?", useUnmergedTree = true).assertIsDisplayed()
        // The card is the surfaceContainer colour, with no border at its edge.
        val bounds = field.getUnclippedBoundsInRoot()
        val image = field.captureToImage().toPixelMap()
        val density = rule.density.density
        val card = Color(0xFFFFFCF6)
        listOf(bounds.width.value / 2 to bounds.height.value / 2, 3f to bounds.height.value / 2).forEach { (x, y) ->
            val px = image[(x * density).toInt(), (y * density).toInt()]
            val distance = abs(card.red - px.red) + abs(card.green - px.green) + abs(card.blue - px.blue)
            assertTrue("card colour at $x,$y was $px", distance < 0.03f)
        }
        field.performTextInput("Hello")
        rule.onNodeWithText("What's going on?", useUnmergedTree = true).assertDoesNotExist()
        field.assertTextEquals("Hello")
    }

    @Test
    fun saveStaysDisabledForBlankText() {
        ui = newUi(text = "   ", hasChanges = true)
        show()
        rule.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun backWithoutChangesLeavesAtOnce() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, closed)
        rule.onNodeWithText("Discard these changes?").assertDoesNotExist()
    }

    @Test
    fun theUpButtonAsksBeforeDiscardingAndKeepEditingStays() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Discard these changes?").assertIsDisplayed()
        assertEquals(0, closed)
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithText("Discard these changes?").assertDoesNotExist()
        assertEquals(0, closed)
    }

    @Test
    fun theSystemBackGestureAsksToo() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        systemBack()
        rule.onNodeWithText("Discard these changes?").assertIsDisplayed()
        assertEquals(0, closed)
    }

    @Test
    fun discardingDropsTheDraftAndLeaves() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        systemBack()
        rule.onNodeWithText("Discard").performClick()
        assertEquals(1, discarded)
        assertEquals(1, closed)
    }

    @Test
    fun aSavedEntryLeavesWithoutAPrompt() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        ui = ui.copy(saved = true, hasChanges = false)
        rule.waitForIdle()
        assertEquals(1, closed)
        rule.onNodeWithText("Discard these changes?").assertDoesNotExist()
    }

    @Test
    fun aMissingEntryShowsACalmNotFoundState() {
        ui = newUi(status = EditorStatus.NOT_FOUND)
        show()
        rule.onNodeWithTag("entryNotFound").assertIsDisplayed()
        rule.onNodeWithText("Entry not found").assertIsDisplayed()
        rule.onNodeWithText("Back").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun aFailedSaveShowsAnErrorAndKeepsTheText() {
        ui = newUi(text = "keep me", hasChanges = true, saveFailed = true)
        show()
        rule.onNodeWithTag("saveError").assertIsDisplayed()
        rule.onNodeWithText("keep me").assertIsDisplayed()
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun aSaveInProgressNeverAsksToDiscard() {
        ui = newUi(text = "x", hasChanges = true, saving = true)
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        systemBack()
        rule.waitForIdle()
        rule.onNodeWithText("Discard these changes?").assertDoesNotExist()
        assertEquals(0, closed)
    }

    @Test
    fun theDateAndTimeButtonsShowJustTheValueAndStillNameThemselvesForScreenReaders() {
        show()
        val locale = rule.activity.resources.configuration.locales[0]
        val dateText = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(today)
        rule.onNodeWithTag("dateButton").assertTextEquals(dateText)
        rule.onNodeWithTag("dateButton").assertContentDescriptionEquals("Date: $dateText")
        val timeTexts = rule.onNodeWithTag("timeButton").fetchSemanticsNode().config[SemanticsProperties.Text]
        assertEquals(1, timeTexts.size)
        assertFalse("the time alone: ${timeTexts[0]}", timeTexts[0].text.contains("Time"))
        rule.onNodeWithTag("timeButton").assertContentDescriptionEquals("Time: ${timeTexts[0].text}")
    }

    @Test
    fun theTextLabelAsksWhatHappenedBecauseTheDayCanBeInThePast() {
        show()
        rule.onNodeWithText("What's going on?").assertIsDisplayed()
    }

    @Test
    fun aFutureTimeSaysSoInsteadOfTheGenericError() {
        ui = newUi(text = "x", hasChanges = true, saveInFuture = true)
        show()
        rule.onNodeWithTag("saveFutureError").assertIsDisplayed()
        rule.onNodeWithTag("saveError").assertDoesNotExist()
    }

    @Test
    fun theDatePickerReadsTheClockWhenItOpensNotWhenTheStateWasBuilt() {
        // The editor state was built on the 22nd; by the time the picker opens the clock says the 23rd.
        val yesterday = today.minusDays(1)
        ui = newUi(date = yesterday)
        clock = Clock.fixed(today.atTime(0, 5).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        show()
        rule.onNodeWithTag("dateButton").performClick()
        rule.onNodeWithText("Monday, November 23, 2026").assertIsEnabled()
        rule.onNodeWithText("Tuesday, November 24, 2026").assertIsNotEnabled()
    }

    @Test
    fun theMoodRowOffersNoneExistingCheckinsAndNewOnes() {
        ui =
            newUi(
                options =
                    listOf(
                        CheckinOption(1, 4, LocalTime.of(9, 0)),
                        CheckinOption(2, 2, LocalTime.of(10, 0)),
                    ),
                choice = CheckinChoice.Attach(1),
            )
        show()
        rule.onNodeWithText("No mood").assertIsDisplayed()
        rule.onNodeWithText("moves from another entry", substring = true).assertDoesNotExist()
        // The options name their mood: "Good at 9:00 AM", where an emoji used to be.
        rule.onNodeWithText("Good at ", substring = true).assertIsSelected()
        rule.onNodeWithText("Low at ", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("New check-in: Good").assertIsDisplayed()
        rule.assertNoEmoji()

        rule.onNodeWithText("Low at ", substring = true).performClick()
        assertEquals(CheckinChoice.Attach(2), choice)
        rule.onNodeWithContentDescription("New check-in: Great").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(CheckinChoice.New(5), choice)
    }

    private fun linkedUi() =
        newUi(
            isNew = false,
            options = listOf(LINKED, CheckinOption(2, 2, LocalTime.of(8, 5))),
            choice = CheckinChoice.Attach(LINKED.id),
            linkedMood = LINKED,
        )

    @Test
    fun anEntryWithAMoodShowsOnlyThatMoodWithClear() {
        ui = linkedUi()
        show()
        rule.onNodeWithTag("linkedMood").assertIsDisplayed()
        rule.onNodeWithText("Good").assertIsDisplayed()
        rule.onNodeWithText("Clear").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        // None of the usual choices, and no warning yet.
        rule.onNodeWithText("No mood").assertDoesNotExist()
        rule.onAllNodesWithTag("checkinOption").assertCountEquals(0)
        rule.onNodeWithContentDescription("New check-in: Good").assertDoesNotExist()
        rule.onNodeWithTag("moodClearedNote").assertDoesNotExist()
    }

    @Test
    fun clearNamesTheMoodItClearsAndTheWarningIsAnnouncedWhenItAppears() {
        ui = linkedUi()
        show()
        rule.onNode(hasText("Clear") and hasContentDescription("Clear mood Good, ", substring = true)).assertExists()
        rule.onNodeWithText("Clear").performClick()
        rule
            .onNode(
                hasText("will be deleted when you save", substring = true) and
                    SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
            ).assertExists()
    }

    @Test
    fun afterClearTheChoicesReturnWithAWarningAndUndoBringsTheMoodBack() {
        ui = linkedUi()
        show()
        rule.onNodeWithText("Clear").performClick()
        rule.onNodeWithTag("linkedMood").assertDoesNotExist()
        rule.onNodeWithTag("moodClearedNote").assertIsDisplayed()
        rule.onNodeWithText("will be deleted when you save", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Good at ", substring = true).assertIsDisplayed()
        rule.onNodeWithText("No mood").assertIsDisplayed().assertIsSelected()
        // Only the day's other check-ins are offered; the cleared one is not.
        rule.onAllNodesWithTag("checkinOption").assertCountEquals(1)
        rule.onNodeWithText("Low at ", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("New check-in: Good").assertIsDisplayed()

        rule.onNodeWithText("Undo").assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithTag("moodClearedNote").assertDoesNotExist()
        rule.onNodeWithTag("linkedMood").assertIsDisplayed()
        rule.onNodeWithText("No mood").assertDoesNotExist()
    }

    @Test
    fun entriesWithoutAMoodKeepTheUsualChoices() {
        ui = newUi(isNew = false, options = listOf(LINKED))
        show()
        rule.onNodeWithTag("linkedMood").assertDoesNotExist()
        rule.onNodeWithText("No mood").assertIsDisplayed()
        rule.onAllNodesWithTag("checkinOption").assertCountEquals(1)
    }

    private companion object {
        val LINKED = CheckinOption(1, 4, LocalTime.of(10, 30))
    }
}
