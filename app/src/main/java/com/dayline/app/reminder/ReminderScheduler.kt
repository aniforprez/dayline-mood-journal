package com.dayline.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.dayline.app.ui.settings.SettingsStore
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalTime
import java.time.ZonedDateTime

private const val ALARM_REQUEST_CODE = 1001
private const val MINUTES_PER_HOUR = 60

/**
 * The daily reminder's one alarm. [schedule] stores the time in [SettingsStore] and arms the alarm; the receiver
 * re-arms it after each fire, and the boot receiver after a reboot or an app update. There is only ever one alarm:
 * every call uses the same `PendingIntent`, so arming again replaces it.
 */
class ReminderScheduler(
    context: Context,
    private val store: SettingsStore,
    private val clock: Clock,
    // Exact alarms need the user's grant on API 31 and 32; injectable so a test can pick the branch.
    private val canScheduleExact: (AlarmManager) -> Boolean = {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || it.canScheduleExactAlarms()
    },
) {
    private val context = context.applicationContext
    private val alarmManager = this.context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /** Stores [minuteOfDay] (minutes after midnight) and arms the next alarm; null turns the reminder off. */
    suspend fun schedule(minuteOfDay: Int?) {
        if (minuteOfDay == null) {
            cancel()
        } else {
            store.setReminderMinuteOfDay(minuteOfDay)
            arm(minuteOfDay)
        }
    }

    /** Turns the reminder off: clears the stored time and the alarm. */
    suspend fun cancel() {
        store.setReminderMinuteOfDay(null)
        alarmManager.cancel(pendingIntent())
    }

    /** Arms the alarm from the stored time, if the reminder is on. */
    suspend fun rearm() {
        store
            .settings()
            .first()
            .reminderMinuteOfDay
            ?.let { arm(it) }
    }

    /**
     * Arms the first alarm at [minuteOfDay] that is after now and on a date the reminder has not already fired
     * for, so a fire that comes a moment early or late never leaves a day without one.
     */
    internal suspend fun arm(minuteOfDay: Int) {
        val lastFired = store.settings().first().reminderLastFired
        val time = LocalTime.of(minuteOfDay / MINUTES_PER_HOUR, minuteOfDay % MINUTES_PER_HOUR)
        val now = ZonedDateTime.now(clock)
        var date = now.toLocalDate()
        while (date.toString() == lastFired || !date.atTime(time).atZone(clock.zone).isAfter(now)) {
            date = date.plusDays(1)
        }
        val at =
            date
                .atTime(time)
                .atZone(clock.zone)
                .toInstant()
                .toEpochMilli()
        val operation = pendingIntent()
        // Without the grant an inexact alarm is close enough.
        if (canScheduleExact(alarmManager)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
    }

    private fun pendingIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
