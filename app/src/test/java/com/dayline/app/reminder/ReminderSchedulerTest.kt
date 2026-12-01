package com.dayline.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class ReminderSchedulerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore
    private lateinit var scheduler: ReminderScheduler
    private val alarms get() = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val notifications
        get() = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)

    private fun millis(
        date: LocalDate,
        time: LocalTime,
    ) = date.atTime(time).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = SettingsStore(createSettingsDataStore(File(folder.root, "s.preferences_pb"), scope))
        scheduler = ReminderScheduler(context, store, clock)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scope.cancel()
    }

    @Test
    fun scheduleLaterTodayArmsOneAlarmTodayAndStoresTheValue() =
        runBlocking {
            scheduler.schedule(21 * 60)
            assertEquals(21 * 60, store.settings().first().reminderMinuteOfDay)
            assertEquals(1, alarms.scheduledAlarms.size)
            assertEquals(
                millis(LocalDate.of(2026, 11, 23), LocalTime.of(21, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun scheduleEarlierThanNowArmsTomorrow() =
        runBlocking {
            scheduler.schedule(19 * 60)
            assertEquals(
                millis(LocalDate.of(2026, 11, 24), LocalTime.of(19, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun reschedulingReplacesTheAlarm() =
        runBlocking {
            scheduler.schedule(21 * 60)
            scheduler.schedule(22 * 60)
            assertEquals(1, alarms.scheduledAlarms.size)
            assertEquals(
                millis(LocalDate.of(2026, 11, 23), LocalTime.of(22, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun cancelClearsTheValueAndTheAlarm() =
        runBlocking {
            scheduler.schedule(21 * 60)
            scheduler.cancel()
            assertNull(store.settings().first().reminderMinuteOfDay)
            assertEquals(0, alarms.scheduledAlarms.size)
        }

    @Test
    fun scheduleNullIsCancel() =
        runBlocking {
            scheduler.schedule(21 * 60)
            scheduler.schedule(null)
            assertEquals(0, alarms.scheduledAlarms.size)
        }

    @Test
    fun withoutExactAlarmsItStillArmsAnAlarm() =
        runBlocking {
            ShadowAlarmManager.setCanScheduleExactAlarms(false)
            scheduler.schedule(21 * 60)
            assertEquals(1, alarms.scheduledAlarms.size)
        }

    @Test
    fun firingPostsOneNotificationAndArmsTomorrow() =
        runBlocking {
            store.setReminderMinuteOfDay(21 * 60)
            ReminderFirer(context, store, scheduler, clock).fire()
            assertEquals(1, notifications.allNotifications.size)
            assertEquals(
                millis(LocalDate.of(2026, 11, 24), LocalTime.of(21, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun firingTwiceOnTheSameDatePostsOnce() =
        runBlocking {
            store.setReminderMinuteOfDay(21 * 60)
            val firer = ReminderFirer(context, store, scheduler, clock)
            firer.fire()
            firer.fire()
            assertEquals(1, notifications.allNotifications.size)
            assertEquals(1, alarms.scheduledAlarms.size)
        }

    @Test
    fun firingWhileOffPostsNothingAndArmsNothing() =
        runBlocking {
            ReminderFirer(context, store, scheduler, clock).fire()
            assertEquals(0, notifications.allNotifications.size)
            assertEquals(0, alarms.scheduledAlarms.size)
        }

    @Test
    fun rearmUsesTheStoredValue() =
        runBlocking {
            store.setReminderMinuteOfDay(21 * 60)
            scheduler.rearm()
            assertEquals(1, alarms.scheduledAlarms.size)
        }

    @Test
    fun rearmDoesNothingWhenOff() =
        runBlocking {
            scheduler.rearm()
            assertEquals(0, alarms.scheduledAlarms.size)
        }

    @Test
    fun notificationTapIntentAsksForANewEntryToday() {
        val today = LocalDate.of(2026, 11, 23)
        val intent = Intent().putExtra(EXTRA_NEW_ENTRY_TODAY, true)
        assertEquals(EditorTarget.New(today), intent.consumeNewEntryRequest(today))
        assertNull("consumed once", intent.consumeNewEntryRequest(today))
        assertNull(Intent().consumeNewEntryRequest(today))
    }
}
