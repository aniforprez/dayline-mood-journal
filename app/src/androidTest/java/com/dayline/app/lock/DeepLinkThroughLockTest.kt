package com.dayline.app.lock

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.core.app.RemoteInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.reminder.QuickReplySaver
import com.dayline.app.reminder.ReminderActions
import com.dayline.app.reminder.buildReminderNotification
import com.dayline.app.shortcut.DeepLinks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Every way into the app goes through the lock: the reminder's tap, the new-entry shortcut and tile (the quick-entry
 * drawer), and the "Check in mood" shortcut. The reminder's own actions stay outside it. The real activities run
 * against the app's own database and settings with a stand-in for the credential prompt, so these tests are meant
 * for the emulator and not for a phone in use.
 */
class DeepLinkThroughLockTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services
    private val credential = FakeDeviceCredential()
    private val scenarios = mutableListOf<ActivityScenario<*>>()

    @Before
    fun setUp() {
        runBlocking {
            services.database.clearAllTables()
            services.settingsStore.setOnboardingDone(true)
        }
        services.appLock.credential = credential
    }

    @After
    fun cleanUp() {
        scenarios.forEach { it.close() }
        runBlocking {
            services.settingsStore.setLockEnabled(false)
            services.database.clearAllTables()
        }
        services.appLock.credential = SystemDeviceCredential
    }

    private fun givenLock(on: Boolean) {
        runBlocking { services.settingsStore.setLockEnabled(on) }
        // As at a cold start.
        services.appLock.relock()
    }

    /** The scenario starts its own task; the link's NEW_TASK/SINGLE_TOP flags would only confuse its bookkeeping. */
    private fun launch(intent: Intent) {
        scenarios += ActivityScenario.launch<android.app.Activity>(intent.setFlags(0))
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun await(condition: () -> Boolean) = rule.waitUntil(TIMEOUT_MILLIS, condition)

    /** The gate shows and has asked for the screen lock, with nothing of [tag] behind it; then it unlocks. */
    private fun gateThenUnlock(tag: String) {
        await { shown("lockScreen") && credential.prompted }
        assertFalse("$tag shows while locked", shown(tag))
        credential.succeed()
        await { !shown("lockScreen") && shown(tag) }
    }

    @Test
    fun aNewEntryLinkAtColdStartWaitsForTheUnlockAndThenOpensTheEditor() {
        givenLock(on = true)
        launch(DeepLinks.newEntryIntent(context))
        gateThenUnlock("entryText")
    }

    @Test
    fun theRemindersTapWhileLockedIsHeldUntilTheUnlock() {
        givenLock(on = true)
        launch(Intent(context, MainActivity::class.java))
        await { shown("lockScreen") && credential.prompted }
        sendFromForeground(checkNotNull(buildReminderNotification(context).contentIntent))
        rule.waitForIdle()
        assertFalse(shown("entryText"))
        credential.succeed()
        await { !shown("lockScreen") && shown("entryText") }
    }

    @Test
    fun theNewEntryShortcutAndTileDrawerWaitsForTheUnlock() {
        givenLock(on = true)
        launch(DeepLinks.quickEntryIntent(context))
        gateThenUnlock("entryText")
    }

    @Test
    fun theCheckInMoodShortcutDrawerWaitsForTheUnlock() {
        givenLock(on = true)
        launch(DeepLinks.quickMoodIntent(context))
        gateThenUnlock("quickMoodSheet")
    }

    @Test
    fun withTheLockOffEachWayInOpensItsScreenDirectly() {
        givenLock(on = false)
        listOf(
            DeepLinks.newEntryIntent(context) to "entryText",
            DeepLinks.quickEntryIntent(context) to "entryText",
            DeepLinks.quickMoodIntent(context) to "quickMoodSheet",
        ).forEach { (intent, tag) ->
            launch(intent)
            await { shown(tag) }
            assertFalse(shown("lockScreen"))
            scenarios.removeAt(0).close()
        }
        assertFalse(credential.prompted)
    }

    @Test
    fun theRemindersMoodActionStaysOutsideTheLock() {
        givenLock(on = true)
        launch(ReminderActions.moodIntent(context))
        await { shown("quickMoodSheet") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
    }

    @Test
    fun theRemindersWriteReplyStaysOutsideTheLock() {
        givenLock(on = true)
        val reply = Intent()
        RemoteInput.addResultsToIntent(
            arrayOf(RemoteInput.Builder(ReminderActions.KEY_REPLY).build()),
            reply,
            Bundle().apply { putCharSequence(ReminderActions.KEY_REPLY, "written while locked") },
        )
        runBlocking { QuickReplySaver(context, services.repository, services.clock).handle(reply) }
        val entries = runBlocking { services.repository.allEntriesOnce() }
        assertEquals(listOf("written while locked"), entries.map { it.text })
    }

    /** Sends [intent] as the app on screen does, which Android 14+ requires to be said out loud. */
    private fun sendFromForeground(intent: PendingIntent) {
        val options =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ActivityOptions
                    .makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    ).toBundle()
            } else {
                null
            }
        intent.send(context, 0, null, null, null, null, options)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
