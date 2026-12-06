package com.dayline.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.shortcut.DeepLinks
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
import org.junit.Assert.assertTrue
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
import java.time.ZoneId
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
    private val alarms get() = ReminderAlarms(shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager))

    /**
     * The reminder's alarms only. The AlarmManager is shared with whatever else the app arms as it starts (the home
     * screen widgets' midnight alarm), so the reminder's are told apart by the receiver they fire.
     */
    private class ReminderAlarms(
        shadow: ShadowAlarmManager,
    ) {
        val scheduledAlarms =
            shadow.scheduledAlarms.filter {
                shadowOf(it.operation).savedIntent.component?.className == ReminderReceiver::class.java.name
            }
    }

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
    fun withoutExactAlarmsItArmsAnInexactAlarm() =
        runBlocking {
            ReminderScheduler(context, store, clock, canScheduleExact = { true }).schedule(21 * 60)
            val exactAlarm = alarms.scheduledAlarms.single()
            ReminderScheduler(context, store, clock, canScheduleExact = { false }).schedule(21 * 60)
            val inexactAlarm = alarms.scheduledAlarms.single()
            assertEquals(exactAlarm.triggerAtTime, inexactAlarm.triggerAtTime)
            assertTrue("inexact has a window", inexactAlarm.windowLengthMs != exactAlarm.windowLengthMs)
        }

    @Test
    fun rearmInANewTimeZoneMovesTheAlarmToTheNewLocalTime() =
        runBlocking {
            val instant = Instant.parse("2026-11-23T20:00:00Z")
            ReminderScheduler(context, store, Clock.fixed(instant, ZoneOffset.UTC)).schedule(21 * 60)
            assertEquals(instant.plusSeconds(3600).toEpochMilli(), alarms.scheduledAlarms.single().triggerAtTime)
            val kolkata = ZoneId.of("Asia/Kolkata") // 01:30 on the 24th there
            ReminderScheduler(context, store, Clock.fixed(instant, kolkata)).rearm()
            assertEquals(
                LocalDate
                    .of(2026, 11, 24)
                    .atTime(21, 0)
                    .atZone(kolkata)
                    .toInstant()
                    .toEpochMilli(),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun armsAtTheSameLocalTimeAcrossALondonDstChange() =
        runBlocking {
            val london = ZoneId.of("Europe/London") // clocks go back on 2026-10-25
            val saturday = Clock.fixed(Instant.parse("2026-10-24T20:00:00Z"), london) // 21:00 BST
            ReminderScheduler(context, store, saturday).schedule(7 * 60)
            assertEquals(
                Instant.parse("2026-10-25T07:00:00Z").toEpochMilli(), // 07:00 GMT, not 06:00Z
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun aDelayedAlarmAfterMidnightStillLeavesTodaysReminder() =
        runBlocking {
            store.setReminderMinuteOfDay(21 * 60)
            val late = Clock.fixed(Instant.parse("2026-11-24T00:30:00Z"), ZoneOffset.UTC)
            ReminderFirer(context, store, ReminderScheduler(context, store, late), late).fire()
            assertEquals(1, notifications.allNotifications.size)
            assertEquals(
                millis(LocalDate.of(2026, 11, 24), LocalTime.of(21, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
        }

    @Test
    fun armSkipsTheDateAlreadyFired() =
        runBlocking {
            store.setReminderMinuteOfDay(21 * 60)
            store.setReminderLastFired("2026-11-23")
            scheduler.rearm() // 20:00 now; 21:00 today is ahead but already fired
            assertEquals(
                millis(LocalDate.of(2026, 11, 24), LocalTime.of(21, 0)),
                alarms.scheduledAlarms.single().triggerAtTime,
            )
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
    fun relaunchFromRecentsDoesNotReopenTheEditor() {
        val intent = DeepLinks.newEntryIntent(context).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(DeepLinks.parse(intent))
    }
}
