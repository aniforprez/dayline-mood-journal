package com.dayline.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.data.CheckinChoice
import com.dayline.app.ui.navigation.AppLayout
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * The editor in a short window (a phone on its side, 800 x 360): the text box fills the height that is left and is
 * never pushed off screen, with or without the keyboard, and every control stays reachable. A tall window keeps
 * the editor as it was. Windows are forced sizes; the keyboard is stood in for by bottom padding.
 */
class EditorShortWindowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock: Clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private var ui by mutableStateOf(newUi())
    private var saved = 0
    private var closed = 0
    private var discarded = 0
    private val choices = mutableListOf<CheckinChoice>()

    private fun newUi(
        text: String = "",
        hasChanges: Boolean = false,
        saveFailed: Boolean = false,
        saveInFuture: Boolean = false,
    ) = EditorUi(
        status = EditorStatus.READY,
        isNew = true,
        date = today,
        time = LocalTime.of(20, 0),
        text = text,
        choice = CheckinChoice.None,
        options = listOf(CheckinOption(1, 4, LocalTime.of(9, 0), linkedElsewhere = false)),
        hasChanges = hasChanges,
        saveFailed = saveFailed,
        saveInFuture = saveInFuture,
    )

    private fun show(
        size: DpSize,
        keyboard: Dp = 0.dp,
    ) {
        val actions =
            EditorActions(
                onTextChange = { ui = ui.copy(text = it, hasChanges = it.isNotEmpty()) },
                onChoiceChange = { choices += it },
                onClearMood = { ui = ui.copy(moodCleared = true, choice = CheckinChoice.None, hasChanges = true) },
                onUndoClearMood = { ui = ui.copy(moodCleared = false, choice = CheckinChoice.Attach(1)) },
                onSave = { saved++ },
                onDiscard = { discarded++ },
                onClose = { closed++ },
            )
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    // The layout is built from the forced size itself: the adaptive library reads the real window's
                    // height, which a forced size does not change.
                    val layout = AppLayout(WindowSizeClass(size.width.value.toInt(), size.height.value.toInt()))
                    CompositionLocalProvider(LocalAppLayout provides layout) {
                        Box(Modifier.fillMaxSize().padding(bottom = keyboard)) { EditorContent(ui, actions, clock) }
                    }
                }
            }
        }
    }

    /** The node is shown whole inside the window, and ends above [limit] (where the keyboard would start). */
    private fun assertWhollyAbove(
        tag: String,
        limit: Dp,
    ) {
        val node = rule.onNodeWithTag(tag)
        node.assertIsDisplayed()
        val shown = node.getBoundsInRoot()
        val whole = node.getUnclippedBoundsInRoot()
        assertEquals("$tag is cut off: $shown of $whole", whole.height.value, shown.height.value, 0.5f)
        assertTrue("$tag ends at ${shown.bottom}, below $limit", shown.bottom <= limit + 0.5.dp)
        assertTrue("$tag starts above the window: ${shown.top}", shown.top >= 0.dp)
    }

    @Test
    fun inAShortWindowTheTextBoxFillsTheHeightAndEverythingIsReachableWithoutScrolling() {
        show(LANDSCAPE)
        assertWhollyAbove("entryText", LANDSCAPE.height)
        // Whatever the box is, it is most of the window, not a sliver.
        val box = rule.onNodeWithTag("entryText").getBoundsInRoot()
        assertTrue("the text box is only ${box.height} high", box.height >= 240.dp)
        rule.onNodeWithTag("shortEditor").assertIsDisplayed()
        rule.onNodeWithTag("dateButton").assertIsDisplayed()
        rule.onNodeWithTag("timeButton").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onNodeWithText("No mood").assertIsDisplayed()
        rule.onNodeWithTag("checkinOption").assertIsDisplayed()
        // The faces are in a column beside the box, not under it.
        val faces = rule.onAllNodesWithContentDescription("New check-in: ", substring = true)
        assertEquals(5, faces.fetchSemanticsNodes().size)
        (0 until 5).forEach { faces[it].assertIsDisplayed() }
        assertTrue("the faces are not beside the box", faces[0].getBoundsInRoot().left >= box.right)
    }

    @Test
    fun withTheKeyboardUpTheTextBoxAndSaveStayAboveIt() {
        val keyboard = KEYBOARD
        show(LANDSCAPE, keyboard)
        val limit = LANDSCAPE.height - keyboard
        assertWhollyAbove("entryText", limit)
        rule.onNodeWithTag("entryText").performTextInput("Hello")
        assertWhollyAbove("entryText", limit)
        assertTrue(rule.onNodeWithTag("entryText").getBoundsInRoot().height >= 100.dp)
        val save = rule.onNodeWithText("Save")
        save.assertIsDisplayed().assertIsEnabled()
        assertTrue(save.getBoundsInRoot().bottom <= limit)
        save.performClick()
        assertEquals(1, saved)
    }

    @Test
    fun longTextScrollsInsideTheBoxAndNeverGrowsItOffScreen() {
        val keyboard = KEYBOARD
        show(LANDSCAPE, keyboard)
        val before = rule.onNodeWithTag("entryText").getBoundsInRoot()
        rule.onNodeWithTag("entryText").performTextInput((1..60).joinToString("\n") { "Line $it" })
        rule.waitForIdle()
        assertWhollyAbove("entryText", LANDSCAPE.height - keyboard)
        val after = rule.onNodeWithTag("entryText").getBoundsInRoot()
        assertEquals(before.height.value, after.height.value, 0.5f)
        rule.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun theDateAndTimePickersMoodChipsAndFacesWorkInAShortWindow() {
        show(LANDSCAPE)
        rule.onNodeWithTag("dateButton").performClick()
        rule.onNodeWithText("Monday, November 23, 2026").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithTag("timeButton").performClick()
        rule.onNodeWithText("Change time").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithTag("checkinOption").performClick()
        rule.onAllNodesWithContentDescription("New check-in: ", substring = true)[2].performClick()
        assertEquals(CheckinChoice.Attach(1), choices[0])
        assertTrue(choices[1] is CheckinChoice.New)
    }

    @Test
    fun anEntrysMoodShowsWithClearInAShortWindowAndClearBringsTheChoicesBack() {
        val linked = CheckinOption(1, 4, LocalTime.of(9, 0), linkedElsewhere = false)
        ui = newUi().copy(isNew = false, linkedMood = linked, choice = CheckinChoice.Attach(1))
        show(LANDSCAPE)
        rule.onNodeWithTag("linkedMood").assertIsDisplayed()
        rule.onNodeWithText("Clear").assertIsDisplayed()
        rule.onNodeWithText("No mood").assertDoesNotExist()
        rule.onNodeWithText("Clear").performClick()
        rule.onNodeWithTag("moodClearedNote").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Undo").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("No mood").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.onNodeWithTag("linkedMood").assertIsDisplayed()
    }

    @Test
    fun backWithUnsavedTextAsksAndDiscardingClosesInAShortWindow() {
        ui = newUi(text = "Something", hasChanges = true)
        show(LANDSCAPE)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Discard these changes?").assertIsDisplayed()
        rule.onNodeWithText("Discard").performClick()
        assertEquals(1, discarded)
        assertEquals(1, closed)
    }

    @Test
    fun theDrawerWindowSeesTheLayoutAndShowsTheShortEditorAndAWideSheet() {
        val actions = EditorActions()
        lateinit var drawer: EditorDrawerState
        rule.setContent {
            drawer = rememberEditorDrawerState()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAppLayout provides AppLayout(WindowSizeClass(800, 360))) {
                    EditorDrawer(drawer) { session ->
                        EditorContent(ui, actions, clock, closeRequests = session.closeRequests)
                    }
                }
            }
        }
        rule.runOnUiThread { drawer.openNew(today) }
        rule.waitForIdle()
        // The sheet is a window of its own, yet it reads the same layout and uses the short editor.
        rule.onNodeWithTag("shortEditor").assertIsDisplayed()
        rule.onNodeWithTag("entryText").assertIsDisplayed()
        rule.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun aFailedSaveMessageIsFullyVisibleWithTheKeyboardUp() {
        ui = newUi(saveFailed = true)
        show(LANDSCAPE, KEYBOARD)
        assertWhollyAbove("saveError", LANDSCAPE.height - KEYBOARD)
        rule.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun aFutureDateMessageIsFullyVisibleWithTheKeyboardUp() {
        ui = newUi(saveInFuture = true)
        show(LANDSCAPE, KEYBOARD)
        assertWhollyAbove("saveFutureError", LANDSCAPE.height - KEYBOARD)
        rule.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun aNarrowShortWindowKeepsTheOrdinaryEditorWithAUsableTextBox() {
        // A phone in split screen: short, but not wide enough for a side column.
        val narrow = DpSize(411.dp, 400.dp)
        show(narrow)
        rule.onNodeWithTag("shortEditor").assertDoesNotExist()
        val box = rule.onNodeWithTag("entryText").getUnclippedBoundsInRoot()
        assertTrue("the text box is only ${box.width} wide", box.width >= 370.dp)
        assertTrue("the text box is only ${box.height} high", box.height >= 200.dp)
        // Save is pinned; the date, chips and faces are reached by scrolling the form.
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onNodeWithTag("entryText").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("dateButton").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("No mood").performScrollTo().assertIsDisplayed()
        rule
            .onAllNodesWithContentDescription(
                "New check-in: ",
                substring = true,
            )[4]
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun aTallWindowKeepsTheEditorAsItWas() {
        show(PORTRAIT)
        rule.onNodeWithTag("shortEditor").assertDoesNotExist()
        rule.onNodeWithText("New entry").assertIsDisplayed()
        // Save is the full-width button under the scrolling form, and the faces sit under the date row.
        val save = rule.onNodeWithText("Save").getBoundsInRoot()
        assertTrue("Save is ${save.width} wide", save.width >= PORTRAIT.width - 40.dp)
        assertTrue(save.bottom > PORTRAIT.height / 2)
        val faces = rule.onAllNodesWithContentDescription("New check-in: ", substring = true)[0].getBoundsInRoot()
        assertTrue(faces.left < PORTRAIT.width / 2)
        rule.onNode(hasContentDescription("Back")).assertIsDisplayed()
    }

    private companion object {
        val LANDSCAPE = DpSize(800.dp, 360.dp)
        val PORTRAIT = DpSize(411.dp, 900.dp)

        /** What Gboard takes of a phone on its side (240 dp of 360 on the emulator), the worst case. */
        val KEYBOARD = 240.dp
    }
}
