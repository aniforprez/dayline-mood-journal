package com.dayline.app.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.dayline.app.R
import com.dayline.app.data.JournalRepository
import com.dayline.app.services
import java.time.Clock
import java.time.LocalDateTime

private const val SAVED_TIMEOUT_MILLIS = 3_000L

/** Receives the "Write" reply from the reminder and saves it, finishing only once the write is done. */
class QuickReplyReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val services = context.services
        runAsync { QuickReplySaver(context, services.repository, services.clock).handle(intent) }
    }
}

/** Saves one reply as one entry for now and updates the reminder. Each broadcast it handles saves at most one. */
class QuickReplySaver(
    private val context: Context,
    private val repository: JournalRepository,
    private val clock: Clock,
) {
    suspend fun handle(intent: Intent) {
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ReminderActions.KEY_REPLY)
        val text = reply?.toString()?.trim().orEmpty()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (text.isEmpty()) {
            // The system shows the reply as sending until the notification changes: put the reminder back as it was.
            manager.notify(NOTIFICATION_ID, buildReminderNotification(context))
            return
        }
        // One reading, so a reply sent at midnight cannot get one day's date and the next day's time.
        val now = LocalDateTime.now(clock)
        repository.addEntry(now.toLocalDate(), now.toLocalTime(), text)
        manager.notify(NOTIFICATION_ID, savedNotification())
    }

    /** Only "Saved": never the reply or any entry text. The system removes it after a moment. */
    private fun savedNotification() =
        NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.reminder_saved))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(SAVED_TIMEOUT_MILLIS)
            .build()
}
