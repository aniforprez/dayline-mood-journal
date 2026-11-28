package com.dayline.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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

    private fun systemBack() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun tapScrim() {
        rule.onNodeWithTag("drawerScrim").performTouchInput { click(Offset(width / 2f, SCRIM_TAP_Y)) }
    }

    private fun sheetHeight(): Float {
        val sheet = rule.onNodeWithTag("drawerSheet").fetchSemanticsNode()
        return sheet.boundsInRoot.height
    }

    private fun dragDown() {
        rule.onNodeWithTag("drawerHeader").performTouchInput {
            swipe(center, Offset(center.x, center.y + DRAG_PX), durationMillis = DRAG_MILLIS)
        }
        rule.waitForIdle()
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
        assertEquals(null, state.open)
        rule.onNodeWithText("Discard changes?").assertDoesNotExist()
    }

    @Test
    fun backWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        systemBack()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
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
        assertEquals(null, state.open)
    }

    @Test
    fun aScrimTapWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        tapScrim()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
        assertTrue(state.open != null)
        rule.onNodeWithText("Discard").performClick()
        assertEquals(1, discarded)
        rule.waitForIdle()
        assertEquals(null, state.open)
    }

    @Test
    fun draggingDownWithUnsavedTextAsksBeforeDiscarding() {
        ui = editorUi(changed = true)
        show()
        open()
        dragDown()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
        assertTrue(state.open != null)
        assertEquals(0, discarded)
    }

    @Test
    fun draggingDownWithNothingUnsavedClosesTheDrawer() {
        show()
        open()
        dragDown()
        assertEquals(null, state.open)
    }

    @Test
    fun draggingUpTakesTheDrawerToFullHeightAndDownBringsItBack() {
        show()
        open()
        dismissKeyboard()
        val collapsed = sheetHeight()
        rule.onNodeWithTag("drawerHeader").performTouchInput {
            swipe(center, Offset(center.x, center.y - DRAG_PX), durationMillis = DRAG_MILLIS)
        }
        rule.waitForIdle()
        val expanded = sheetHeight()
        assertTrue("collapsed $collapsed, expanded $expanded", expanded > collapsed)
        dragDown()
        val back = sheetHeight()
        assertEquals(collapsed, back, 1f)
        assertTrue(state.open != null)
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
        assertEquals(null, state.open)
        rule.onNodeWithText("Save").assertDoesNotExist()
    }

    @Test
    fun aTapOnTheScreenBelowRightAfterSaveReachesItWhileTheScrimFadesOut() {
        var behindTaps = 0
        rule.setContent {
            state = rememberEditorDrawerState()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                Box(Modifier.fillMaxSize()) {
                    Button(
                        onClick = { behindTaps++ },
                        modifier = Modifier.align(Alignment.TopCenter).testTag("behindButton"),
                    ) { Text("behind") }
                    EditorDrawer(state) { session ->
                        EditorContent(
                            ui = ui,
                            actions = EditorActions(onClose = session.onClose),
                            clock = clock,
                            closeRequests = session.closeRequests,
                        )
                    }
                }
            }
        }
        open()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { state.close() }
        rule.mainClock.advanceTimeBy(EXIT_MIDWAY_MILLIS)
        rule.onNodeWithTag("behindButton").performClick()
        assertEquals(1, behindTaps)
    }

    @Test
    fun aBackInTheFirstFrameIsNotLostBeforeTheEditorStartsListening() {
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
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { state.openNew(today) }
        repeat(FRAMES_TO_REGISTER_BACK) { rule.mainClock.advanceTimeByFrame() }
        systemBack()
        rule.mainClock.advanceTimeBy(LATE_COLLECTOR_MILLIS * 2)
        assertEquals(1, closed)
        assertEquals(null, state.open)
    }

    @Test
    fun theDiscardQuestionOfOneOpeningIsNotCarriedToTheNext() {
        ui = editorUi(changed = true)
        show()
        open()
        systemBack()
        rule.onNodeWithText("Discard changes?").assertIsDisplayed()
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
        rule.onNodeWithTag("entryText").assertIsFocused()
    }

    @Test
    fun openingAnEntryFocusesTheTextFieldWithTheCursorAtTheEnd() {
        ui = editorUi(changed = true)
        show()
        open { state.openEntry(5) }
        val field = rule.onNodeWithTag("entryText")
        field.assertIsFocused()
        field.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.TextSelectionRange,
                TextRange(editorUi(changed = true).text.length),
            ),
        )
    }

    @Test
    fun aRotationDoesNotStealFocusBackFromWhereTheUserPutIt() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            state = rememberEditorDrawerState()
            DrawerHost(state)
        }
        open()
        rule.onNodeWithTag("entryText").assertIsFocused()
        rule.runOnUiThread { focusManager?.clearFocus() }
        rule.waitForIdle()
        rule.onNodeWithTag("entryText").assertIsNotFocused()

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithTag("entryText").assertIsNotFocused()
    }

    private companion object {
        const val KEYBOARD_SETTLE_MILLIS = 1_000L
        const val EXIT_MIDWAY_MILLIS = 100L
        const val LATE_COLLECTOR_MILLIS = 300L
        const val FRAMES_TO_REGISTER_BACK = 5
        const val DRAG_PX = 400f
        const val DRAG_MILLIS = 200L
        const val SCRIM_TAP_Y = 20f
    }
}
