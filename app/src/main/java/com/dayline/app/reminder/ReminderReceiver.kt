package com.dayline.app.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

internal const val CHANNEL_ID = "daily_reminder"
internal const val NOTIFICATION_ID = 1
private const val TAP_REQUEST_CODE = 1002
private const val HALF_DAY_HOURS = 12
private const val SECONDS_PER_MINUTE = 60L

/** Posts the reminder, at most once a day, and arms the next day's alarm. */
class ReminderFirer(
    private val context: Context,
    private val store: SettingsStore,
    private val scheduler: ReminderScheduler,
    private val clock: Clock,
) {
    suspend fun fire() {
        val settings = store.settings().first()
        val minute = settings.reminderMinuteOfDay ?: return
        val now = LocalDateTime.now(clock)
        // An alarm delayed past midnight (Doze, inexact) is still yesterday's: today's reminder stays ahead.
        val due = now.toLocalDate().atTime(LocalTime.ofSecondOfDay(minute * SECONDS_PER_MINUTE))
        val hoursEarly = Duration.between(now, due).toHours()
        val occurrence = if (hoursEarly >= HALF_DAY_HOURS) now.toLocalDate().minusDays(1) else now.toLocalDate()
        if (settings.reminderLastFired != occurrence.toString()) {
            store.setReminderLastFired(occurrence.toString())
            post()
        }
        // The next alarm skips the date just fired for, so an alarm a moment early cannot re-arm for the same minute.
        scheduler.arm(minute)
    }

    private fun post() = postReminderNotification(context)
}

/**
 * Posts the reminder now, when the app's notifications are on. The alarm uses it once a day; debug builds also offer
 * it in Settings as a test reminder, which never counts as the day's reminder.
 */
fun postReminderNotification(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (!manager.areNotificationsEnabled()) return
    manager.createNotificationChannel(
        NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ),
    )
    manager.notify(NOTIFICATION_ID, buildReminderNotification(context))
}

/** The reminder: tapping it opens the editor for today; its actions only write and never open the app. */
internal fun buildReminderNotification(context: Context): Notification {
    val open =
        PendingIntent.getActivity(
            context,
            TAP_REQUEST_CODE,
            DeepLinks.newEntryIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    return NotificationCompat
        .Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(R.string.reminder_title))
        .setContentText(context.getString(R.string.reminder_text))
        .setContentIntent(open)
        .setAutoCancel(true)
        .apply { ReminderActions.build(context).forEach(::addAction) }
        .build()
}

/** Fires when the reminder's alarm goes off. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val services = context.services
        runAsync {
            ReminderFirer(context, services.settingsStore, services.reminderScheduler, services.clock).fire()
        }
    }
}

/** Runs [block] off the main thread while keeping the receiver alive until it ends. */
internal fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}
