package com.dayline.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dayline.app.reminder.runAsync
import com.dayline.app.services

/** Midnight, a changed clock or zone, and a new version of the app: the widgets show the right "today". */
class WidgetDayReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in ACTIONS) return
        val services = context.services
        runAsync { services.widgetUpdater.refreshAll() }
    }

    private companion object {
        val ACTIONS =
            setOf(
                Intent.ACTION_DATE_CHANGED, // Only as the action of MidnightAlarm's own intent.
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
    }
}
