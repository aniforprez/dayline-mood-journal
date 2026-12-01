package com.dayline.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.data.CheckinChoice
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** The drawer around the real editor content, with a fake state in place of the view model. */
class EditorDrawerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private lateinit var state: EditorDrawerState
    private var ui by mutableStateOf(editorUi())
    private var discarded = 0
    private var focusManager: FocusManager? = null

    private fun editorUi(changed: Boolean = false) =
        EditorUi(
            status = EditorStatus.READY,
            isNew = true,
            date = today,
            time = LocalTime.of(20, 0),
            text = if (changed) "unsaved words" else "",
            choice = CheckinChoice.None,
            hasChanges = changed,
        )

    private fun show() {
        rule.setContent {
            state = rememberEditorDrawerState()
            DrawerHost(state)
        }
    }

    @Composable
    private fun DrawerHost(drawer: EditorDrawerState) {
        focusManager = LocalFocusManager.current
        DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
            Box(Modifier.fillMaxSize()) {
                Text("behind the drawer", Modifier.align(Alignment.TopCenter))
                EditorDrawer(drawer) { session ->
                    EditorContent(
                        ui = ui.copy(isNew = session.target is EditorTarget.New),
                        actions = EditorActions(onDiscard = { discarded++ }, onClose = session.onClose),
                        clock = clock,
                        closeRequests = session.closeRequests,
                        chrome = session.chrome,
                    )
                }
            }
        }
    }

    private fun open(change: () -> Unit = { state.openNew(today) }) {
        rule.runOnUiThread { change() }
        rule.waitForIdle()
    }

    /** Opening focuses the text field and so raises the keyboard, which fills the screen; size tests want it away. */
    private fun dismissKeyboard() {
        rule.runOnUiThread {
            focusManager?.clearFocus()
            WindowCompat
                .getInsetsController(rule.activity.window, rule.activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        Thread.sleep(KEYBOARD_SETTLE_MILLIS)
        rule.waitForIdle()
    }

    /** A close waits for the keyboard to go first, which takes real time: wait for the drawer state to be closed. */
    private fun assertDrawerClosed() {
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) { state.open == null }
        assertEquals(null, state.open)
    }

    /** The system Back, delivered to the window that has focus (the sheet's, while it is open). */
    private fun systemBack() {
        // The first Back of a raised keyboard is the keyboard's own, so the keyboard goes first; then one Back asks
        // to hide the sheet. A few tries, as a Back can land while a window is still settling.
        dismissKeyboard()
        repeat(BACKS_TO_HIDE) {
            val asked = rule.onAllNodesWithText("Discard changes?").fetchSemanticsNodes().isNotEmpty()
            if (state.open != null && !asked) pressBack()
        }
    }

    private fun pressBack() {
        InstrumentationRegistry
            .getInstrumentation()
            .uiAutomation
            .executeShellCommand("input keyevent KEYCODE_BACK")
            .close()
        Thread.sleep(BACK_SETTLE_MILLIS)
        rule.waitForIdle()
    }

    /** A tap on the scrim: on the screen above the sheet, where the sheet's own scrim is. */
    private fun tapScrim() {
        // The scrim is the strip of screen above the full-height sheet.
        dismissKeyboard()
        rule.onNodeWithContentDescription("Close sheet").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** The top of the sheet's content on the screen, or a huge number while there is no sheet. */
    private fun sheetTop(): Float =
        rule
            .onAllNodesWithTag("drawerSheet")
            .fetchSemanticsNodes()
            .firstOrNull()
            ?.boundsInRoot
            ?.top ?: Float.MAX_VALUE

    private fun assertDiscardAsked() {
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) {
            rule.onAllNodesWithText("Discard changes?").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
    }

    private fun assertFocused() {
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) {
            runCatching { rule.onNodeWithTag("entryText").assertIsFocused() }.isSuccess
        }
    }

    /** One drag down: the sheet has a single height, so this already asks to hide it. */
    private fun dragDown() {
        dismissKeyboard()
        rule.onNodeWithTag("drawerSheet").performTouchInput {
            swipe(Offset(centerX, 30f), Offset(centerX, 30f + DRAG_PX), durationMillis = DRAG_MILLIS)
        }
        rule.waitForIdle()
        Thread.sleep(BACK_SETTLE_MILLIS)
    }

    @Test
    fun theDrawerIsAbsentUntilOpenedAndLeavesTheScreenBehindInPlace() {
        show()
        rule.onNodeWithText("Save").assertDoesNotExist()
        open()
        dismissKeyboard()
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onNodeWithText("New entry").assertIsDisplayed()
        rule.onNodeWithText("behind the drawer").assertIsDisplayed()
    }

    @Test
    fun anEntryOpensTheEditTitle() {
        show()
        open { state.openEntry(5) }
        rule.onNodeWithText("New entry").assertDoesNotExist()
    }

    @Test
    fun backWithNothingUnsavedClosesTheDrawer() {
        show()
        open()
        systemBack()
        rule.waitForIdle()
        assertDrawerClosed()
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
    }

    @Test
    fun backWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        systemBack()
        assertDiscardAsked()
        assertTrue(state.open != null)
        rule.onNodeWithText("Keep editing").performClick()
        assertTrue(state.open != null)
        assertEquals(0, discarded)
    }

    @Test
    fun aScrimTapWithNothingUnsavedClosesTheDrawer() {
        show()
        open()
        tapScrim()
        rule.waitForIdle()
        assertDrawerClosed()
    }

    @Test
    fun aScrimTapWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        tapScrim()
        assertDiscardAsked()
        assertTrue(state.open != null)
        rule.onNodeWithText("Discard").performClick()
        assertEquals(1, discarded)
        rule.waitForIdle()
        assertDrawerClosed()
    }

    @Test
    fun oneDragDownWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        dragDown()
        assertDiscardAsked()
        assertTrue(state.open != null)
        assertEquals(0, discarded)
    }

    @Test
    fun draggingDownWithNothingUnsavedClosesTheDrawer() {
        show()
        open()
        dragDown()
        assertDrawerClosed()
    }

    @Test
    fun theDrawerSurvivesRotationWithItsTarget() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            state = rememberEditorDrawerState()
            DrawerHost(state)
        }
        open { state.openEntry(5) }
        dismissKeyboard()
        rule.onNodeWithText("Edit entry").assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(EditorTarget.Entry(5), state.open?.target)
        // Restored without taking focus again, so no keyboard: the header is where it was.
        rule.onNodeWithText("Edit entry").assertIsDisplayed()
    }

    @Test
    fun aClosedDrawerStaysClosedAfterRotation() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            state = rememberEditorDrawerState()
            DrawerHost(state)
        }
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertDrawerClosed()
        rule.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun aBackBeforeTheEditorStartsListeningIsNotLost() {
        var closed = 0
        rule.setContent {
            state = rememberEditorDrawerState()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                EditorDrawer(state) { session ->
                    // An editor that is slow to start collecting: the request must wait for it.
                    LaunchedEffect(session.closeRequests) {
                        delay(LATE_COLLECTOR_MILLIS)
                        session.closeRequests.collect {
                            closed++
                            session.onClose()
                        }
                    }
                    Text("late editor")
                }
            }
        }
        rule.runOnUiThread { state.openNew(today) }
        rule.onNodeWithText("late editor").assertIsDisplayed()
        systemBack()
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) { closed == 1 }
        assertDrawerClosed()
    }

    @Test
    fun theDiscardQuestionOfOneOpeningIsNotCarriedToTheNext() {
        ui = editorUi(changed = true)
        show()
        open()
        systemBack()
        assertDiscardAsked()
        // Another opening replaces this one at once.
        rule.runOnUiThread {
            state.close()
            state.openNew(today)
        }
        rule.waitForIdle()
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
    }

    @Test
    fun theDrawerPanelIsAnnouncedAsAPaneAndGroupsItsContentForTalkBack() {
        show()
        open()
        val sheet = rule.onNodeWithTag("drawerSheet")
        sheet.assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Entry editor"))
        sheet.assert(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true))
    }

    @Test
    fun openingFromPlusFocusesTheTextField() {
        show()
        open()
        assertFocused()
    }

    @Test
    fun openingAnEntryFocusesTheTextFieldWithTheCursorAtTheEnd() {
        ui = editorUi(changed = true)
        show()
        open { state.openEntry(5) }
        val field = rule.onNodeWithTag("entryText")
        assertFocused()
        field.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.TextSelectionRange,
                TextRange(editorUi(changed = true).text.length),
            ),
        )
    }

    @Test
    fun aRotationRemembersThatTheEditorHasTakenTheFocusAlready() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            state = rememberEditorDrawerState()
            DrawerHost(state)
        }
        open()
        assertFocused()
        assertTrue("the editor took the focus once", state.focusAsked)

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        assertTrue("a rotation does not ask for the focus again", state.focusAsked)
    }

    @Test
    fun theKeyboardIsGoneBeforeTheDrawerStartsToLeave() {
        show()
        open()
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) { keyboardShown() }
        rule.onNodeWithContentDescription("Close sheet").performSemanticsAction(SemanticsActions.OnClick)
        // The state flips to closed (and the slide starts) only after the keyboard has gone.
        var keyboardWhenClosing: Boolean? = null
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) {
            val closed = state.open == null
            if (closed) keyboardWhenClosing = keyboardShown()
            closed
        }
        assertEquals(false, keyboardWhenClosing)
    }

    @Test
    fun theSheetSlidesStraightToFullHeightAndHasNoHalfHeight() {
        show()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { state.openNew(today) }
        val tops = mutableListOf<Float>()
        repeat(OPEN_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { sheetTop() }.getOrNull()?.takeIf { it < Float.MAX_VALUE }?.let { tops += it }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        dismissKeyboard()
        val fullTop = sheetTop()
        assertTrue("it ends at full height: $fullTop", fullTop < FULL_HEIGHT_TOP_PX)
        assertTrue("it slides up through places in between: $tops", tops.any { it > fullTop + 1f })
        assertTrue("one slide, only ever up: $tops", tops.zipWithNext().all { (a, b) -> b <= a + 1f })
        // One height only: the handle drags it away (Dismiss) and never offers a half height.
        val handle = rule.onNodeWithContentDescription("Drag handle")
        handle.assertHeightIsAtLeast(48.dp)
        handle.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
        assertTrue(
            "no half height to collapse to",
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun theSheetSlidesDownWhenItCloses() {
        show()
        open()
        dismissKeyboard()
        rule.waitUntil(CLOSE_TIMEOUT_MILLIS) { sheetTop() < FULL_HEIGHT_TOP_PX }
        val start = sheetTop()
        rule.mainClock.autoAdvance = false
        systemBack()
        val tops = mutableListOf<Float>()
        repeat(SLIDE_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { sheetTop() }.getOrNull()?.let { tops += it }
        }
        rule.mainClock.autoAdvance = true
        assertTrue("it moved through places in between: $tops", tops.any { it > start + 1f })
        assertTrue("it never moves up: $tops", tops.zipWithNext().all { (a, b) -> b >= a - 1f })
    }

    private fun keyboardShown(): Boolean {
        var shown = false
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            shown = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown
    }

    private companion object {
        const val CLOSE_TIMEOUT_MILLIS = 5_000L
        const val KEYBOARD_SETTLE_MILLIS = 1_000L
        const val LATE_COLLECTOR_MILLIS = 300L
        const val DRAG_PX = 1200f
        const val DRAG_MILLIS = 200L
        const val OPEN_FRAMES = 60
        const val BACK_SETTLE_MILLIS = 500L
        const val BACKS_TO_HIDE = 3
        const val FULL_HEIGHT_TOP_PX = 200f
        const val SLIDE_FRAMES = 30
    }
}
