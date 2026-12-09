package com.dayline.app.ui.lock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.lock.FakeDeviceCredential
import com.dayline.app.lock.SystemDeviceCredential
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.RelockAfter
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class LockScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun showsALockAndAsksForTheScreenLockOnceWhenItAppears() {
        var asked = 0
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { LockScreen(onUnlock = { asked++ }) }
        }
        rule.onNodeWithTag("lockIcon").assertIsDisplayed()
        rule.onNodeWithText("Dayline is locked").assertIsDisplayed()
        rule.waitForIdle()
        assertEquals(1, asked)
        rule.onNodeWithText("Unlock").performClick()
        assertEquals(2, asked)
    }
}

/**
 * The real [MainActivity] with the lock on and a stand-in for the credential prompt. The tests set the lock and the
 * onboarding flag, so they are meant for the emulator and not for a phone in use.
 */
class MainActivityLockTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services
    private val credential = FakeDeviceCredential()
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun givenLock(on: Boolean) {
        runBlocking {
            services.settingsStore.setOnboardingDone(true)
            services.settingsStore.setLockEnabled(on)
        }
        services.appLock.credential = credential
        // As at a cold start.
        services.appLock.relock()
    }

    private fun launch() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun textShown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun secure(): Boolean {
        var flags = 0
        checkNotNull(scenario).onActivity { flags = it.window.attributes.flags }
        return flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    }

    @After
    fun cleanUp() {
        scenario?.close()
        runBlocking {
            services.settingsStore.setLockEnabled(false)
            services.settingsStore.setRelockAfter(RelockAfter.FIVE_MINUTES)
            services.database.clearAllTables()
        }
        services.appLock.credential = SystemDeviceCredential
    }

    @Test
    fun aColdStartWithTheLockOnShowsTheGateUntilUnlocked() {
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") && credential.prompted }
        assertFalse(textShown("Today"))
        assertTrue(secure())
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { !shown("lockScreen") && textShown("Today") }
    }

    @Test
    fun withTheLockOffTheAppOpensDirectlyAndIsNotSecure() {
        givenLock(on = false)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("Today") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
        assertFalse(secure())
    }

    @Test
    fun movingBetweenScreensNeverLocks() {
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { credential.prompted }
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("Today") }
        listOf("Calendar", "Mood", "Settings", "Today").forEach {
            rule.onNodeWithContentDescription(it).performClick()
            rule.waitForIdle()
            assertFalse("locked on $it", shown("lockScreen"))
        }
        assertFalse(credential.prompted)
    }

    @Test
    fun withoutAScreenLockTheAppOpensAndExplainsTheLockIsInactive() {
        credential.secure = false
        credential.result = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockInactiveDialog") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { !shown("lockInactiveDialog") && textShown("Today") }
    }

    @Test
    fun anOddCredentialResultOnAPhoneWithAScreenLockKeepsTheGateUpWithNoJournalText() {
        credential.result = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
        runBlocking {
            services.database.clearAllTables()
            services.repository.addEntry(LocalDate.now(), LocalTime.of(0, 1), "not for strangers")
        }
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") && credential.prompted }
        assertFalse(shown("lockInactiveDialog"))
        assertFalse(anywhere("not for strangers"))
        assertFalse(textShown("Today"))
    }

    /** Whether [text] shows anywhere: in the activity's window or in any sheet or dialog window over it. */
    private fun anywhere(text: String) =
        runCatching {
            rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    /** Unlocked, on Home, with the editor open and [text] typed into it. */
    private fun writing(text: String) {
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { credential.prompted }
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("Today") }
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("entryText") }
        rule.onNodeWithTag("entryText").performTextInput(text)
        rule.waitUntil(TIMEOUT_MILLIS) { anywhere(text) }
    }

    /** Waits out the moment between the old window and the new one, which has no compose hierarchy at all. */
    private fun awaitAcrossRecreate(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!runCatching(condition).getOrDefault(false)) {
            check(System.currentTimeMillis() < until) { "condition never met" }
            Thread.sleep(POLL_MILLIS)
        }
    }

    @Test
    fun anOpenEditorIsGoneWhileLockedAndBackWithItsTextAfterTheUnlock() {
        writing("secret words")
        services.appLock.relock()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") && credential.prompted }
        rule.waitForIdle()
        assertFalse("the editor's text shows over the gate", anywhere("secret words"))
        assertFalse(shown("entryText"))
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { !shown("lockScreen") && anywhere("secret words") }
    }

    @Test
    fun aDeleteQuestionQuotingAnEntryIsGoneWhileLocked() {
        runBlocking {
            services.database.clearAllTables()
            services.repository.addEntry(LocalDate.now(), LocalTime.of(0, 1), "a private line")
        }
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { credential.prompted }
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("a private line") }
        rule.onNodeWithText("a private line").performTouchInput { longClick() }
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("Delete this entry?") }
        services.appLock.relock()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") }
        rule.waitForIdle()
        assertFalse(anywhere("Delete this entry?"))
        assertFalse(anywhere("a private line"))
        runBlocking { services.database.clearAllTables() }
    }

    @Test
    fun aRestoredActivityStaysBehindTheGateAndGetsItsEditorBackAfterTheUnlock() {
        writing("kept for later")
        services.appLock.relock()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") && credential.prompted }
        checkNotNull(scenario).recreate()
        awaitAcrossRecreate { shown("lockScreen") && credential.prompted }
        rule.waitForIdle()
        assertFalse("the restored editor shows over the gate", anywhere("kept for later"))
        credential.succeed()
        awaitAcrossRecreate { !shown("lockScreen") && anywhere("kept for later") }
    }

    @Test
    fun aSaveWhileTheGateIsUpStillCarriesTheOpenEditorsState() {
        writing("kept through a second save")
        services.appLock.relock()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockScreen") && credential.prompted }
        rule.waitForIdle()
        // What the system takes when the user leaves without unlocking; process death then restores from it.
        var sessions: Bundle? = null
        checkNotNull(scenario).onActivity {
            val saved = Bundle()
            InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved)
            sessions = saved.findBundle(EditorSessions.SAVED_STATE_KEY)
        }
        assertTrue("no editor state was saved behind the gate", sessions?.isEmpty == false)
    }

    @Suppress("DEPRECATION") // Bundle.get is the only untyped read, to walk the registry's nesting.
    private fun Bundle.findBundle(key: String): Bundle? =
        getBundle(key) ?: keySet().firstNotNullOfOrNull { (get(it) as? Bundle)?.findBundle(key) }

    @Test
    fun leavingTheAppAndComingBackLocksThroughTheRealProcessLifecycle() {
        runBlocking {
            services.database.clearAllTables()
            services.repository.addEntry(LocalDate.now(), LocalTime.of(0, 1), "not for strangers")
            services.settingsStore.setRelockAfter(RelockAfter.IMMEDIATELY)
        }
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { credential.prompted }
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { textShown("not for strangers") }
        // Home, as the user presses it; the process counts as gone a moment after its last activity stops.
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        awaitAcrossRecreate { checkNotNull(scenario).state == Lifecycle.State.CREATED }
        Thread.sleep(PROCESS_STOP_DELAY_MILLIS)
        // Back through the reminder's link, which must wait for the unlock.
        context.startActivity(DeepLinks.newEntryIntent(context))
        awaitAcrossRecreate { shown("lockScreen") && credential.prompted }
        rule.waitForIdle()
        assertFalse(anywhere("not for strangers"))
        assertFalse(shown("entryText"))
        credential.succeed()
        rule.waitUntil(TIMEOUT_MILLIS) { !shown("lockScreen") && shown("entryText") }
        runBlocking {
            services.database.clearAllTables()
            services.settingsStore.setRelockAfter(RelockAfter.FIVE_MINUTES)
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 100L

        // ProcessLifecycleOwner reports the stop 700 ms after the last activity stops.
        const val PROCESS_STOP_DELAY_MILLIS = 1_500L
    }
}
