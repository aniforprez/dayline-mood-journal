package com.dayline.app.widget

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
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

    @Before
    fun clearTheAlarmTheAppArmedAsItStarted() {
        while (shadowOf(alarms).nextScheduledAlarm != null) Unit
    }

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

    private val london = ZoneId.of("Europe/London")

    private fun londonClock(local: String) = MovableClock(LocalDateTime.parse(local).atZone(london).toInstant(), london)

    @Test
    fun onTheDayTheClocksGoForwardMidnightIsStillTheNextLocalMidnight() {
        // 28 March 2027: 01:00 GMT becomes 02:00 BST, so that day is 23 hours long.
        MidnightAlarm(context, londonClock("2027-03-28T00:30:00")).arm()
        assertEquals(Instant.parse("2027-03-28T23:00:00Z").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun theNightBeforeTheClocksGoForwardTheAlarmIsStillTheLocalMidnight() {
        MidnightAlarm(context, londonClock("2027-03-27T22:00:00")).arm()
        assertEquals(Instant.parse("2027-03-28T00:00:00Z").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun onTheDayTheClocksGoBackMidnightIsStillTheNextLocalMidnight() {
        // 25 October 2026: 02:00 BST becomes 01:00 GMT, so that day is 25 hours long.
        MidnightAlarm(context, londonClock("2026-10-25T00:30:00")).arm()
        assertEquals(Instant.parse("2026-10-26T00:00:00Z").toEpochMilli(), nextAlarm().triggerAtTime)
    }

    @Test
    fun theHourThatRepeatsDoesNotMoveTheAlarmToTheEarlierMidnight() {
        // The second 01:30 of 25 October (GMT) is already past 00:00 BST: the next midnight is the 26th.
        val repeated = Instant.parse("2026-10-25T01:30:00Z")
        MidnightAlarm(context, MovableClock(repeated, london)).arm()
        assertEquals(Instant.parse("2026-10-26T00:00:00Z").toEpochMilli(), nextAlarm().triggerAtTime)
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
    fun startingTheUpdaterArmsTheAlarmWithoutWaitingForAWrite() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            WidgetUpdater(MidnightAlarm(context, clock)) {}.start(scope, db, MutableStateFlow(AppSettings()))
            assertEquals(at("2026-12-07T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun armingByItselfSetsTheAlarmAndTouchesNoWidget() {
        var updated = 0
        WidgetUpdater(MidnightAlarm(context, clock)) { updated++ }.armMidnight()
        assertEquals(at("2026-12-07T00:00:00").toEpochMilli(), nextAlarm().triggerAtTime)
        assertEquals(0, updated)
    }

    @Test
    fun onlyOneAlarmEverExists() {
        val midnight = MidnightAlarm(context, clock)
        midnight.arm()
        midnight.arm()
        assertEquals(1, shadowOf(alarms).scheduledAlarms.size)
    }
}
