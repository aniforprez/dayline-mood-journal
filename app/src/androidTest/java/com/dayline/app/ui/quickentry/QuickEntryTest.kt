package com.dayline.app.ui.quickentry

import android.content.Context
import android.view.WindowManager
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
import com.dayline.app.lock.FakeDeviceCredential
import com.dayline.app.lock.SystemDeviceCredential
import com.dayline.app.shortcut.DeepLinks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        services.draftStore.delete(QUICK_ENTRY_DRAFT_ID)
    }

    @After
    fun cleanUp() {
        scenario?.close()
        services.draftStore.delete(QUICK_ENTRY_DRAFT_ID)
        runBlocking { services.database.clearAllTables() }
    }

    private fun draft() = services.draftStore.read(QUICK_ENTRY_DRAFT_ID)

    private fun entries() = runBlocking { services.repository.allEntriesOnce() }

    private fun field() = rule.onNodeWithTag("entryText")

    /** Launches the drawer (closing any earlier one) and waits for its text box. */
    private fun open() {
        scenario?.close()
        scenario = ActivityScenario.launch(DeepLinks.quickEntryIntent(context))
        rule.waitUntil(TIMEOUT_MILLIS) { editorTextShown() }
    }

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
            if (!closed()) {
                InstrumentationRegistry
                    .getInstrumentation()
                    .uiAutomation
                    .executeShellCommand("input keyevent KEYCODE_BACK")
                    .close()
                Thread.sleep(BACK_SETTLE_MILLIS)
            }
        }
    }

    @Test
    fun theSheetOpensWithTheTextFieldFocusedAndTheKeyboardUp() {
        open()
        rule.waitUntil(TIMEOUT_MILLIS) { keyboardShown() }
        field().assertIsFocused()
        rule.onNodeWithText("What's going on?").assertExists()
        rule.onNodeWithText("Save").assertExists()
        rule.onNodeWithText("More").assertExists()
    }

    @Test
    fun saveIsDisabledWhileTheTextIsBlank() {
        open()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        field().performTextInput("   ")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        field().performTextInput("words")
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun saveWritesOneEntryForNowWithNoMoodAndFinishes() {
        open()
        field().performTextInput("a quick note")
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        val entry = entries().single()
        assertEquals("a quick note", entry.text)
        assertEquals(LocalDate.now(services.clock), entry.date)
        assertTrue(runBlocking { services.repository.allCheckinsOnce() }.isEmpty())
    }

    @Test
    fun leavingWithTextKeepsItAsADraftAndReopeningShowsItWithClear() {
        open()
        rule.onNodeWithText("Clear").assertDoesNotExist()
        field().performTextInput("not yet")
        systemBack()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertEquals("not yet", draft())
        assertTrue(entries().isEmpty())
        open()
        field().assertTextContains("not yet")
        rule.onNodeWithText("Clear").assertExists()
    }

    @Test
    fun clearEmptiesTheTextAndDeletesTheDraft() {
        services.draftStore.write(QUICK_ENTRY_DRAFT_ID, "old words")
        open()
        rule.onNodeWithText("Clear").performClick()
        rule.onNodeWithText("old words").assertDoesNotExist()
        rule.onNodeWithText("Clear").assertDoesNotExist()
        assertNull(draft())
        systemBack()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertNull(draft())
    }

    @Test
    fun undoAfterClearBringsTheTextAndTheDraftBackAndTypingEndsTheUndo() {
        services.draftStore.write(QUICK_ENTRY_DRAFT_ID, "old words")
        open()
        rule.onNodeWithText("Undo").assertDoesNotExist()
        rule.onNodeWithText("Clear").performClick()
        // The sheet is a window of its own, which the rule does not wait for.
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }
        field().assertTextContains("old words")
        assertEquals("old words", draft())
        rule.onNodeWithText("Clear").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        field().performTextInput("new")
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun theDrawerIsKeptOutOfScreenshotsWhileTheLockIsOn() {
        runBlocking { services.settingsStore.setLockEnabled(true) }
        services.appLock.credential = FakeDeviceCredential()
        try {
            scenario = ActivityScenario.launch(DeepLinks.quickEntryIntent(context))
            rule.waitUntil(TIMEOUT_MILLIS) { secure() }
        } finally {
            runBlocking { services.settingsStore.setLockEnabled(false) }
            services.appLock.credential = SystemDeviceCredential
        }
    }

    private fun secure(): Boolean {
        var flags = 0
        checkNotNull(scenario).onActivity { flags = it.window.attributes.flags }
        return flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    }

    @Test
    fun saveDeletesTheDraftAndMoreLeavesItToTheEditorThatTakesTheText() {
        services.draftStore.write(QUICK_ENTRY_DRAFT_ID, "saved words")
        open()
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertNull(draft())
        services.draftStore.write(QUICK_ENTRY_DRAFT_ID, "moved words")
        open()
        rule.onNodeWithText("More").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        // The app's editor stores the text as its own draft and then lets this one go; More does not.
        rule.waitUntil(TIMEOUT_MILLIS) { draft() == null }
    }

    @Test
    fun dismissingWhenEmptyFinishesAtOnceLeavingNoDraft() {
        open()
        systemBack()
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertTrue(entries().isEmpty())
        assertNull(draft())
    }

    @Test
    fun moreOpensTheEditorInTheAppWithTheTextAndClosesTheDrawer() {
        open()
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
