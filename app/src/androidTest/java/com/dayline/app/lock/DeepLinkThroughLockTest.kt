package com.dayline.app.lock

import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.reminder.NOTIFICATION_ID
import com.dayline.app.reminder.ReminderActions
import com.dayline.app.reminder.buildReminderNotification
import com.dayline.app.reminder.postReminderNotification
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.quickentry.QUICK_ENTRY_DRAFT_ID
import com.dayline.app.widget.WidgetActions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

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
        services.draftStore.delete(QUICK_ENTRY_DRAFT_ID)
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

    // During an activity hand-off there is briefly no Compose hierarchy; that is "not shown yet", not a failure.
    private fun shown(tag: String) =
        try {
            rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        } catch (e: IllegalStateException) {
            if (e.message?.contains("No compose hierarchies found") != true) throw e
            false
        }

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
    fun clearAndUndoInTheRemindersDrawerNeverSwapItForTheGate() {
        givenLock(on = true)
        launch(ReminderActions.writeIntent(context))
        await { shown("entryText") }
        rule.onNodeWithTag("entryText").performTextInput("abc")
        rule.onNodeWithText("Clear").performClick()
        await { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Undo").performClick()
        await { rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }
        // A draft now exists, but the drawer was opened without the gate and stays that way while it is resumed.
        // Checked every frame or so for a moment, so a swap fails the test as soon as it happens.
        val until = System.currentTimeMillis() + SETTLE_MILLIS
        while (System.currentTimeMillis() < until) {
            assertFalse("the gate replaced the drawer", shown("lockScreen"))
            Thread.sleep(POLL_MILLIS)
        }
        assertFalse(credential.prompted)
        assertTrue(shown("entryText"))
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
    fun theWidgetsMoodActionStaysOutsideTheLockWhileTheShortcutsStaysBehindIt() {
        givenLock(on = true)
        launch(WidgetActions.moodIntent(context))
        await { shown("quickMoodSheet") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
    }

    @Test
    fun theRemindersWriteActionOpensTheDrawerWithoutTheGate() {
        givenLock(on = true)
        launch(ReminderActions.writeIntent(context))
        await { shown("entryText") }
        assertFalse(shown("lockScreen"))
        assertFalse(credential.prompted)
    }

    @Test
    fun theRemindersWriteActionWithASavedDraftWaitsForTheUnlockBeforeShowingIt() {
        services.draftStore.write(QUICK_ENTRY_DRAFT_ID, "private words")
        givenLock(on = true)
        launch(ReminderActions.writeIntent(context))
        gateThenUnlock("entryText")
        rule.onNodeWithTag("entryText").assertTextContains("private words")
    }

    @Test
    fun textTypedBeforeTheLockReturnsIsStillThereAfterTheUnlock() {
        givenLock(on = true)
        launch(DeepLinks.quickEntryIntent(context))
        gateThenUnlock("entryText")
        rule.onNodeWithTag("entryText").performTextInput("abc")
        // Home: the drawer stops (and keeps a draft); coming back finds the app locked again.
        scenarios.last().moveToState(Lifecycle.State.CREATED)
        services.appLock.relock()
        scenarios.last().moveToState(Lifecycle.State.RESUMED)
        gateThenUnlock("entryText")
        rule.onNodeWithTag("entryText").assertTextContains("abc")
        scenarios.last().moveToState(Lifecycle.State.CREATED)
        assertEquals("abc", services.draftStore.read(QUICK_ENTRY_DRAFT_ID))
    }

    @Test
    fun savingFromTheRemindersDrawerWhileLockedWritesTodaysEntry() {
        givenLock(on = true)
        launch(ReminderActions.writeIntent(context))
        await { shown("entryText") }
        rule.onNodeWithTag("entryText").performTextInput("written while locked")
        rule.onNodeWithText("Save").performClick()
        await { runBlocking { services.repository.allEntriesOnce() }.isNotEmpty() }
        val entry = runBlocking { services.repository.allEntriesOnce() }.single()
        assertEquals("written while locked", entry.text)
        assertEquals(LocalDate.now(services.clock), entry.date)
        assertFalse(credential.prompted)
    }

    @Test
    fun moreFromTheRemindersDrawerShowsTheGateThenTheEditorWithTheText() {
        givenLock(on = true)
        launch(ReminderActions.writeIntent(context))
        await { shown("entryText") }
        rule.onNodeWithTag("entryText").performTextInput("carried over")
        rule.onNodeWithText("More").performClick()
        await { shown("lockScreen") && credential.prompted }
        assertFalse(shown("entryText"))
        credential.succeed()
        await { !shown("lockScreen") && shown("entryText") }
        rule.onNodeWithTag("entryText").assertTextContains("carried over")
    }

    @Test
    fun openingTheDrawerFromTheRemindersWriteTakesTheReminderDown() {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        postReminderNotification(context)
        await { manager.activeNotifications.any { it.id == NOTIFICATION_ID } }
        givenLock(on = false)
        launch(ReminderActions.writeIntent(context))
        await { manager.activeNotifications.none { it.id == NOTIFICATION_ID } }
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
        const val SETTLE_MILLIS = 700L
        const val POLL_MILLIS = 50L
    }
}
