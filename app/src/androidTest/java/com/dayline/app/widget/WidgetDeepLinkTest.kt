package com.dayline.app.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.DaylineApp
import com.dayline.app.lock.FakeDeviceCredential
import com.dayline.app.lock.SystemDeviceCredential
import com.dayline.app.shortcut.DeepLinks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * What a widget tap does on the phone: the intents the widgets fire (see WidgetTilesTest for which widget fires which)
 * open the right screen or drawer, behind the app lock when it is on, except the mood drawer, which only writes and
 * so is never gated; and a face on the Mood check-in widget writes a check-in
 * with no screen at all, lock on or off. The real activities run against the app's own database and settings with a
 * stand-in for the credential prompt, so these tests are meant for the emulator.
 */
class WidgetDeepLinkTest {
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
        services.appLock.relock()
    }

    private fun launch(intent: Intent) {
        scenarios += ActivityScenario.launch<Activity>(intent.setFlags(0))
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun await(condition: () -> Boolean) = rule.waitUntil(TIMEOUT_MILLIS, condition)

    private val widgetIntents
        get() =
            listOf(
                // The Write widget, the write half of Mood + write, and every write action in a widget.
                DeepLinks.quickEntryIntent(context) to "entryText",
            )

    /** What the Week strip and Today's entries open, with an entry each on yesterday and today to open them on. */
    private fun screenIntents(): List<Pair<Intent, String>> {
        val today = LocalDate.now(services.clock)
        val entry =
            runBlocking {
                services.repository.addEntry(today.minusDays(1), LocalTime.of(9, 0), "yesterday")
                services.repository.addEntry(today, LocalTime.of(9, 0), "today")
            }
        return listOf(
            DeepLinks.dayIntent(context, today.minusDays(1)) to "dayList", // A day in the Week strip.
            DeepLinks.entryIntent(context, entry) to "entryText", // A row of Today's entries.
            DeepLinks.homeIntent(context) to "homeList", // Today's header.
        )
    }

    @Test
    fun withTheLockOffTheWeekAndTodayIntentsOpenTheirScreens() {
        givenLock(on = false)
        screenIntents().forEach { (intent, tag) ->
            launch(intent)
            await { shown(tag) }
            assertFalse(shown("lockScreen"))
            scenarios.removeAt(0).close()
        }
        assertFalse(credential.prompted)
    }

    @Test
    fun withTheLockOnTheWeekAndTodayIntentsShowTheGateAndThenTheirScreens() {
        givenLock(on = true)
        screenIntents().forEach { (intent, tag) ->
            launch(intent)
            await { shown("lockScreen") && credential.prompted }
            assertFalse("$tag shows while locked", shown(tag))
            credential.succeed()
            await { !shown("lockScreen") && shown(tag) }
            scenarios.removeAt(0).close()
            services.appLock.relock()
        }
    }

    @Test
    fun theMoodDrawerFromAWidgetOpensWithoutTheGateWithTheLockOnOrOff() {
        listOf(true, false).forEach { lockOn ->
            givenLock(on = lockOn)
            launch(WidgetActions.moodIntent(context))
            await { shown("quickMoodSheet") }
            assertFalse(shown("lockScreen"))
            scenarios.removeAt(0).close()
        }
        assertFalse(credential.prompted)
    }

    @Test
    fun withTheLockOffEachWidgetIntentOpensItsDrawer() {
        givenLock(on = false)
        widgetIntents.forEach { (intent, tag) ->
            launch(intent)
            await { shown(tag) }
            assertFalse(shown("lockScreen"))
            scenarios.removeAt(0).close()
        }
        assertFalse(credential.prompted)
    }

    @Test
    fun withTheLockOnEachWidgetIntentShowsTheGateAndThenItsDrawerAfterTheUnlock() {
        givenLock(on = true)
        widgetIntents.forEach { (intent, tag) ->
            launch(intent)
            await { shown("lockScreen") && credential.prompted }
            assertFalse("$tag shows while locked", shown(tag))
            credential.succeed()
            await { !shown("lockScreen") && shown(tag) }
            scenarios.removeAt(0).close()
            services.appLock.relock()
        }
    }

    @Test
    fun aFaceOnTheMoodWidgetAddsACheckinForNowWithTheLockOn() {
        givenLock(on = true)
        runBlocking { WidgetCheckin(services.repository, services.clock, services.widgetUpdater::refreshAll).add(2) }
        val saved = runBlocking { services.repository.allCheckinsOnce() }.single()
        assertEquals(2, saved.level)
        assertEquals(LocalDate.now(services.clock), saved.date)
        assertFalse("no screen lock prompt", credential.prompted)
    }

    @Test
    fun theWidgetsSnapshotShowsTheNewMoodWithTheLockOn() {
        givenLock(on = true)
        runBlocking { WidgetCheckin(services.repository, services.clock, services.widgetUpdater::refreshAll).add(4) }
        val today = LocalDate.now(services.clock)
        assertEquals(4, runBlocking { services.widgetData.load(today) }.todayMood)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
