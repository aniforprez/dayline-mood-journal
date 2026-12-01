package com.dayline.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dayline.app.services

/** Re-arms the reminder after a reboot or an app update, which both clear alarms. Does nothing when it is off. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val scheduler = context.services.reminderScheduler
        runAsync { scheduler.rearm() }
    }
}
