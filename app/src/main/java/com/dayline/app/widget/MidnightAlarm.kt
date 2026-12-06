package com.dayline.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.Clock
import java.time.ZonedDateTime

private const val MIDNIGHT_REQUEST_CODE = 1005

/**
 * The one alarm that rolls the widgets' "today" over at midnight. `ACTION_DATE_CHANGED` is not delivered to a
 * manifest receiver from Android 8, so this alarm stands in for it. It is inexact (no permission needed; a few
 * minutes late is fine), and every refresh, including the one this alarm causes, arms the next one. Every call uses
 * the same `PendingIntent`, so arming again replaces the alarm.
 */
class MidnightAlarm(
    context: Context,
    private val clock: Clock,
) {
    private val context = context.applicationContext
    private val alarmManager = this.context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun arm() {
        val midnight =
            ZonedDateTime
                .now(clock)
                .toLocalDate()
                .plusDays(1)
                .atStartOfDay(clock.zone)
                .toInstant()
                .toEpochMilli()
        val intent = Intent(Intent.ACTION_DATE_CHANGED).setClass(context, WidgetDayReceiver::class.java)
        val operation =
            PendingIntent.getBroadcast(
                context,
                MIDNIGHT_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarmManager.set(AlarmManager.RTC, midnight, operation)
    }
}
