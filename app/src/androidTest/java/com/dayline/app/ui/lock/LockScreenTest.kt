package com.dayline.app.ui.lock

import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.lock.FakeDeviceCredential
import com.dayline.app.lock.SystemDeviceCredential
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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
        runBlocking { services.settingsStore.setLockEnabled(false) }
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
        credential.result = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        givenLock(on = true)
        launch()
        rule.waitUntil(TIMEOUT_MILLIS) { shown("lockInactiveDialog") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { !shown("lockInactiveDialog") && textShown("Today") }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
