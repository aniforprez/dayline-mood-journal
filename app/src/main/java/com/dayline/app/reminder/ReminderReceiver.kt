package com.dayline.app.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dayline.app.MainActivity
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** Extra on the intent that opens [MainActivity] from the reminder: open the editor for a new entry today. */
const val EXTRA_NEW_ENTRY_TODAY = "com.dayline.app.extra.NEW_ENTRY_TODAY"

private const val CHANNEL_ID = "daily_reminder"
private const val NOTIFICATION_ID = 1
private const val TAP_REQUEST_CODE = 1002

/** The editor target this intent asks for, once: the extra is removed so a recreated activity does not repeat it. */
fun Intent.consumeNewEntryRequest(today: LocalDate): EditorTarget? {
    if (!getBooleanExtra(EXTRA_NEW_ENTRY_TODAY, false)) return null
    removeExtra(EXTRA_NEW_ENTRY_TODAY)
    return EditorTarget.New(today)
}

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
        val today = LocalDate.now(clock)
        if (settings.reminderLastFired != today.toString()) {
            store.setReminderLastFired(today.toString())
            post()
        }
        // Always the next day, so an alarm that fires a moment early cannot re-arm for the same minute.
        scheduler.arm(minute, after = today)
    }

    private fun post() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val open =
            PendingIntent.getActivity(
                context,
                TAP_REQUEST_CODE,
                Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_NEW_ENTRY_TODAY, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            android.app.Notification
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(context.getString(R.string.reminder_text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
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
