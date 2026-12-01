package com.dayline.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dayline.app.services

// A reboot or an app update clears alarms; a time zone or clock change leaves the old instant at the wrong local time.
private val REARM_ACTIONS =
    setOf(
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_TIMEZONE_CHANGED,
        Intent.ACTION_TIME_CHANGED,
    )

/** Re-arms the reminder after a reboot, app update, or time zone or clock change. Does nothing when it is off. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in REARM_ACTIONS) return
        val scheduler = context.services.reminderScheduler
        runAsync { scheduler.rearm() }
    }
}
