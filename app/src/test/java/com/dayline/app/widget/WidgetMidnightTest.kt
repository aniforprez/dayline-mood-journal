package com.dayline.app.widget

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** "Today" rolls over at midnight: an inexact alarm for the next local midnight, set again after each refresh. */
@RunWith(RobolectricTestRunner::class)
class WidgetMidnightTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val zone = ZoneId.of("Asia/Kolkata")

    private class MovableClock(
        var now: Instant,
        private val zone: ZoneId,
    ) : Clock() {
        override fun getZone() = zone

        override fun withZone(zone: ZoneId): Clock = MovableClock(now, zone)

        override fun instant() = now
    }

    private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant()

    private val clock = MovableClock(at("2026-12-06T22:00:00"), zone)

    private fun nextAlarm() = checkNotNull(shadowOf(alarms).nextScheduledAlarm)

    @Test
    fun theAlarmIsForTheNextLocalMidnight() {
        MidnightAlarm(context, clock).arm()
        assertEquals(at("2026-12-07T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun justAfterMidnightTheNextOneIsTheFollowingMidnight() {
        clock.now = at("2026-12-07T00:00:05")
        MidnightAlarm(context, clock).arm()
        assertEquals(at("2026-12-08T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun theAlarmNeedsNoExactAlarmGrant() {
        MidnightAlarm(context, clock).arm()
        val alarm = nextAlarm() // Reading it takes it off the list.
        assertEquals(0L, alarm.interval)
        assertEquals(AlarmManager.RTC, alarm.type)
    }

    @Test
    fun theAlarmIsAnExplicitBroadcastToTheDayReceiver() {
        MidnightAlarm(context, clock).arm()
        val saved = shadowOf(nextAlarm().operation).savedIntent
        assertEquals(WidgetDayReceiver::class.java.name, saved.component?.className)
        assertEquals(Intent.ACTION_DATE_CHANGED, saved.action)
    }

    @Test
    fun everyRefreshSetsTheAlarmAgainSoItIsRescheduledAfterItFires() {
        val updater = WidgetUpdater(MidnightAlarm(context, clock)) {}
        assertNull(shadowOf(alarms).nextScheduledAlarm)
        runBlocking { updater.refreshAll() }
        assertEquals(at("2026-12-07T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
        clock.now = at("2026-12-07T00:00:30") // The alarm fired and the receiver refreshed.
        runBlocking { updater.refreshAll() }
        assertEquals(at("2026-12-08T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun onlyOneAlarmEverExists() {
        val midnight = MidnightAlarm(context, clock)
        midnight.arm()
        midnight.arm()
        assertEquals(1, shadowOf(alarms).scheduledAlarms.size)
    }
}
