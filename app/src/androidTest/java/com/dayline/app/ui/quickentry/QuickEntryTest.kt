package com.dayline.app.ui.quickentry

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.shortcut.DeepLinks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * The real [QuickEntryActivity] against the app's own database. The tests clear the database and set the onboarding
 * flag, so they are meant for the emulator and not for a phone with a journal on it.
 */
class QuickEntryTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services
    private var scenario: ActivityScenario<QuickEntryActivity>? = null

    @Before
    fun setUp() {
        runBlocking {
            services.database.clearAllTables()
            services.settingsStore.setOnboardingDone(true)
        }
        scenario = ActivityScenario.launch(DeepLinks.quickEntryIntent(context))
    }

    @After
    fun cleanUp() {
        scenario?.close()
        runBlocking { services.database.clearAllTables() }
    }

    private fun entries() = runBlocking { services.repository.allEntriesOnce() }

    private fun field() = rule.onNodeWithTag("entryText")

    private fun awaitSheet() = rule.waitUntil(TIMEOUT_MILLIS) { editorTextShown() }

    private fun closed() = checkNotNull(scenario).state == Lifecycle.State.DESTROYED

    private fun keyboardShown(): Boolean {
        var shown = false
        checkNotNull(scenario).onActivity {
            shown =
                ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown
    }

    /** A system Back to the window that has focus (the sheet's); the first Back of a raised keyboard is its own. */
    private fun systemBack() {
        repeat(BACKS_TO_DISMISS) {
            if (!closed() && !discardAsked()) {
                InstrumentationRegistry
                    .getInstrumentation()
                    .uiAutomation
                    .executeShellCommand("input keyevent KEYCODE_BACK")
                    .close()
                Thread.sleep(BACK_SETTLE_MILLIS)
            }
        }
    }

    /** False too while there is no compose hierarchy at all, as when the activity has just finished. */
    private fun discardAsked() =
        runCatching {
            rule
                .onAllNodesWithText(
                    "Discard these changes?",
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }.getOrDefault(false)

    private fun awaitDiscardQuestion() = rule.waitUntil(TIMEOUT_MILLIS) { discardAsked() }

    @Test
    fun theSheetOpensWithTheTextFieldFocusedAndTheKeyboardUp() {
        awaitSheet()
        rule.waitUntil(TIMEOUT_MILLIS) { keyboardShown() }
        field().assertIsFocused()
        rule.onNodeWithText("What's going on?").assertExists()
        rule.onNodeWithText("Save").assertExists()
        rule.onNodeWithText("More").assertExists()
    }

    @Test
    fun saveIsDisabledWhileTheTextIsBlank() {
        awaitSheet()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        field().performTextInput("   ")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        field().performTextInput("words")
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun saveWritesOneEntryForNowWithNoMoodAndFinishes() {
        awaitSheet()
        field().performTextInput("a quick note")
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        val entry = entries().single()
        assertEquals("a quick note", entry.text)
        assertEquals(LocalDate.now(services.clock), entry.date)
        assertTrue(runBlocking { services.repository.allCheckinsOnce() }.isEmpty())
    }

    @Test
    fun dismissingWithTextAsksAndKeepEditingKeepsTheText() {
        awaitSheet()
        field().performTextInput("not yet")
        systemBack()
        awaitDiscardQuestion()
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { !discardAsked() }
        field().assertTextContains("not yet")
        assertTrue(!closed())
        assertTrue(entries().isEmpty())
    }

    @Test
    fun dismissingWithTextAndChoosingDiscardFinishesWritingNothing() {
        awaitSheet()
        field().performTextInput("let it go")
        systemBack()
        awaitDiscardQuestion()
        rule.onNodeWithText("Discard").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertTrue(entries().isEmpty())
    }

    @Test
    fun dismissingWhenEmptyFinishesAtOnce() {
        awaitSheet()
        systemBack()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertTrue(entries().isEmpty())
    }

    @Test
    fun moreOpensTheEditorInTheAppWithTheTextAndClosesTheDrawer() {
        awaitSheet()
        field().performTextInput("carry me over")
        val monitor =
            InstrumentationRegistry
                .getInstrumentation()
                .addMonitor(MainActivity::class.java.name, null, false)
        rule.onNodeWithText("More").performClick()
        val started = InstrumentationRegistry.getInstrumentation().waitForMonitorWithTimeout(monitor, TIMEOUT_MILLIS)
        assertTrue("MainActivity was started", started != null)
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        rule.waitUntil(TIMEOUT_MILLIS) { editorTextShown() }
        field().assertTextContains("carry me over")
        assertTrue("nothing is saved by More", entries().isEmpty())
        started?.finish()
    }

    private fun editorTextShown(): Boolean =
        runCatching { rule.onAllNodesWithTag("entryText").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val BACK_SETTLE_MILLIS = 600L
        const val BACKS_TO_DISMISS = 3
    }
}
