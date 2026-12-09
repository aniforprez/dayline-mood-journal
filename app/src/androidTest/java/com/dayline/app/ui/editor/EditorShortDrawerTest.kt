package com.dayline.app.ui.editor

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.test.platform.app.InstrumentationRegistry
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.data.CheckinChoice
import com.dayline.app.ui.navigation.AppLayout
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * The drawer with the short editor, which has no drag handle: every way of closing it still goes through the
 * editor's own discard question, and a screen reader still has a way to dismiss it. The layout is declared (the
 * sheet is a window of its own, as large as the emulator's screen), as the keyboard and the sheet's insets are real.
 */
class EditorShortDrawerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private lateinit var state: EditorDrawerState
    private var ui by mutableStateOf(editorUi(""))
    private var layout by mutableStateOf(AppLayout(WindowSizeClass(800, 360)))
    private var discarded = 0

    private fun editorUi(text: String) =
        EditorUi(
            status = EditorStatus.READY,
            isNew = true,
            date = today,
            time = LocalTime.of(20, 0),
            text = text,
            choice = CheckinChoice.None,
            hasChanges = text.isNotEmpty(),
        )

    private fun show(text: String) {
        ui = editorUi(text)
        rule.setContent {
            state = rememberEditorDrawerState()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAppLayout provides layout) {
                    EditorDrawer(state) { session ->
                        EditorContent(
                            ui = ui,
                            actions =
                                EditorActions(
                                    onTextChange = { ui = ui.copy(text = it, hasChanges = it.isNotEmpty()) },
                                    onDiscard = { discarded++ },
                                    onClose = session.onClose,
                                ),
                            clock = clock,
                            closeRequests = session.closeRequests,
                        )
                    }
                }
            }
        }
        rule.runOnUiThread { state.openNew(today) }
        rule.waitForIdle()
        rule.onNodeWithTag("shortEditor").assertIsDisplayed()
    }

    private fun assertClosed() {
        rule.waitUntil(TIMEOUT) { state.open == null }
    }

    private fun assertAskedAndStillOpen(text: String) {
        rule.waitUntil(TIMEOUT) { rule.onAllNodesWithText("Discard these changes?").fetchSemanticsNodes().isNotEmpty() }
        assertNotNull("the sheet closed without asking", state.open)
        assertEquals("the text was lost", text, ui.text)
        assertEquals(0, discarded)
    }

    private fun scrim() = rule.onNodeWithContentDescription("Close sheet")

    @Test
    fun theScrimClosesAnEditorWithNothingUnsaved() {
        show("")
        scrim().performSemanticsAction(SemanticsActions.OnClick)
        assertClosed()
    }

    @Test
    fun theScrimWithTextAsksAndKeepsTheText() {
        show("My words")
        scrim().performSemanticsAction(SemanticsActions.OnClick)
        assertAskedAndStillOpen("My words")
    }

    @Test
    fun theEditorsBackButtonClosesWhenEmptyAndAsksWithText() {
        show("")
        rule.onNodeWithContentDescription("Back").performClick()
        assertClosed()
    }

    @Test
    fun theEditorsBackButtonWithTextAsksAndKeepsTheText() {
        show("My words")
        rule.onNodeWithContentDescription("Back").performClick()
        assertAskedAndStillOpen("My words")
    }

    @Test
    fun systemBackWithTextAsksAndKeepsTheText() {
        show("My words")
        systemBack()
        assertAskedAndStillOpen("My words")
    }

    /**
     * The real system Back, sent once the sheet's window is the one with input focus: a key sent while the activity's
     * window still has it (the sheet's window takes focus a moment after it is added, longer on a loaded emulator)
     * goes to the activity and is lost, and nothing answers it. Injected directly, which returns once the key has
     * been dispatched, so no `input` process has to start first.
     */
    private fun systemBack() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        rule.waitUntil(TIMEOUT) {
            // The sheet's compose root is the view of its own window.
            (rule.onNodeWithTag("drawerSheet").fetchSemanticsNode().root as? View)?.hasWindowFocus() == true
        }
        val now = SystemClock.uptimeMillis()
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach {
            automation.injectInputEvent(KeyEvent(now, now, it, KeyEvent.KEYCODE_BACK, 0), true)
        }
    }

    @Test
    fun aScreenReaderCanDismissWithoutTheHandleAndIsAskedAboutTheText() {
        show("My words")
        rule.onNodeWithTag("drawerSheet").performSemanticsAction(SemanticsActions.Dismiss)
        assertAskedAndStillOpen("My words")
        rule.onNodeWithText("Keep editing").performClick()
        ui = editorUi("")
        rule.waitForIdle()
        rule.onNodeWithTag("drawerSheet").performSemanticsAction(SemanticsActions.Dismiss)
        assertClosed()
    }

    @Test
    fun aDragDownOnTheTextBoxOrTheSideColumnWithTextDoesNotCloseTheSheet() {
        show("My words")
        rule.onNodeWithTag("entryText").performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithTag("drawerSheet").performTouchInput {
            swipe(Offset(width - 100f, 200f), Offset(width - 100f, 900f), durationMillis = 300)
        }
        rule.waitForIdle()
        Thread.sleep(SETTLE)
        assertNotNull("a drag closed the sheet", state.open)
        assertEquals("My words", ui.text)
        assertEquals(0, discarded)
    }

    @Test
    fun switchingTheLayoutWithTextKeepsTheTextAndTheSheet() {
        show("My words")
        layout = AppLayout(WindowSizeClass(411, 900))
        rule.waitForIdle()
        rule.onNodeWithTag("shortEditor").assertDoesNotExist()
        rule.onNodeWithTag("entryText").assertTextEquals("My words")
        layout = AppLayout(WindowSizeClass(800, 360))
        rule.waitForIdle()
        rule.onNodeWithTag("shortEditor").assertIsDisplayed()
        rule.onNodeWithTag("entryText").assertTextEquals("My words")
        assertNotNull(state.open)
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val SETTLE = 500L
    }
}
