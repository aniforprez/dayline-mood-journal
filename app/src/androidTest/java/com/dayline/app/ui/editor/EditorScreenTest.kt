package com.dayline.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.dayline.app.data.CheckinChoice
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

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
    ) = EditorUi(
        status = status,
        isNew = true,
        date = today,
        time = LocalTime.of(20, 0),
        text = text,
        choice = choice,
        options = options,
        today = today,
        now = LocalTime.of(20, 0),
        hasChanges = hasChanges,
        saveFailed = saveFailed,
    )

    private fun show() {
        val actions =
            EditorActions(
                onTextChange = { ui = ui.copy(text = it, hasChanges = it.isNotEmpty()) },
                onChoiceChange = { choice = it },
                onSave = { saved++ },
                onDiscard = { discarded++ },
                onClose = { closed++ },
            )
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { EditorContent(ui, actions) }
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
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
    }

    @Test
    fun theUpButtonAsksBeforeDiscardingAndKeepEditingStays() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
        assertEquals(0, closed)
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
        assertEquals(0, closed)
    }

    @Test
    fun theSystemBackGestureAsksToo() {
        ui = newUi(text = "x", hasChanges = true)
        show()
        systemBack()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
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
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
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
    fun theMoodRowOffersNoneExistingCheckinsAndNewOnes() {
        ui =
            newUi(
                options =
                    listOf(
                        CheckinOption(1, 4, LocalTime.of(9, 0), linkedElsewhere = false),
                        CheckinOption(2, 2, LocalTime.of(10, 0), linkedElsewhere = true),
                    ),
                choice = CheckinChoice.Attach(1),
            )
        show()
        rule.onNodeWithText("No mood").assertIsDisplayed()
        rule.onNodeWithText("moves from another entry", substring = true).assertIsDisplayed()
        rule.onNodeWithText("🙂", substring = true).assertIsSelected()

        rule.onNodeWithText("moves from another entry", substring = true).performClick()
        assertEquals(CheckinChoice.Attach(2), choice)
        rule.onNodeWithContentDescription("New check-in: Great").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(CheckinChoice.New(5), choice)
    }
}
