package com.dayline.app.reminder

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.dayline.app.R
import com.dayline.app.ui.quickentry.QuickEntryActivity
import com.dayline.app.ui.quickmood.QuickMoodActivity

private const val WRITE_REQUEST_CODE = 1003
private const val MOOD_REQUEST_CODE = 1004

/**
 * The two actions on the reminder. Neither opens the app or shows journal data: "Write" opens the quick-entry drawer,
 * "How are you feeling?" opens the small mood sheet. Both need an unlocked phone on API 31+.
 */
object ReminderActions {
    fun build(context: Context): List<NotificationCompat.Action> = listOf(write(context), mood(context))

    /** Marks the quick-entry drawer as opened from the reminder, which keeps it outside the app lock. */
    const val ACTION_WRITE = "com.dayline.app.action.REMINDER_WRITE"

    /** The quick-entry drawer as the reminder's action opens it. */
    fun writeIntent(context: Context): Intent =
        Intent(ACTION_WRITE)
            .setClass(context, QuickEntryActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun write(context: Context): NotificationCompat.Action {
        val open =
            PendingIntent.getActivity(
                context,
                WRITE_REQUEST_CODE,
                writeIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Action
            .Builder(R.drawable.ic_notification, context.getString(R.string.reminder_action_write), open)
            .setShowsUserInterface(true)
            .setAuthenticationRequired(true)
            .build()
    }

    /** Marks the mood drawer as opened from the reminder, which keeps it outside the app lock. */
    const val ACTION_MOOD = "com.dayline.app.action.REMINDER_MOOD"

    /** The mood drawer as the reminder's action opens it. */
    fun moodIntent(context: Context): Intent =
        Intent(ACTION_MOOD)
            .setClass(context, QuickMoodActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY)

    private fun mood(context: Context): NotificationCompat.Action {
        val open =
            PendingIntent.getActivity(
                context,
                MOOD_REQUEST_CODE,
                moodIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Action
            .Builder(R.drawable.ic_notification, context.getString(R.string.reminder_action_mood), open)
            .setShowsUserInterface(true)
            .setAuthenticationRequired(true)
            .build()
    }
}
