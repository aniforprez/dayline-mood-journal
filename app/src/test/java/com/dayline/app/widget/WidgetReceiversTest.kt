package com.dayline.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * A widget that is placed and never touched must still roll over at midnight, also after a force-stop cleared the
 * alarm: every widget's receiver arms the midnight alarm when its first widget is placed and on every update.
 */
@RunWith(RobolectricTestRunner::class)
class WidgetReceiversTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)

    private val receivers: List<DaylineWidgetReceiver> =
        listOf(
            WriteWidgetReceiver(),
            MoodWidgetReceiver(),
            MoodTileWidgetReceiver(),
            MoodWriteWidgetReceiver(),
            WeekWidgetReceiver(),
            TodayWidgetReceiver(),
        )

    @Before
    fun clearAlarms() {
        // The app arms the alarm as it starts; what is under test is the receivers' own arming.
        while (alarms.nextScheduledAlarm != null) Unit
    }

    private fun midnightAlarms() =
        alarms.scheduledAlarms.filter {
            shadowOf(it.operation).savedIntent.component?.className == WidgetDayReceiver::class.java.name
        }

    @Test
    fun placingTheFirstWidgetArmsTheMidnightAlarm() {
        receivers.forEach { receiver ->
            while (alarms.nextScheduledAlarm != null) Unit
            receiver.onEnabled(context)
            assertEquals("${receiver::class.simpleName} arms it", 1, midnightAlarms().size)
        }
    }

    @Test
    fun anUpdateArmsTheMidnightAlarmToo() {
        receivers.forEach { receiver ->
            while (alarms.nextScheduledAlarm != null) Unit
            val update =
                Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(1))
            // Glance finishes the broadcast from its own coroutine, so it needs the PendingResult that the system hands
            // a real broadcast; without one the coroutine fails later, in whichever test happens to be running.
            val pending =
                ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(
                    ShadowBroadcastPendingResult::class.java,
                    "create",
                    ClassParameter.from(Int::class.javaPrimitiveType, 0),
                    ClassParameter.from(String::class.java, null),
                    ClassParameter.from(Bundle::class.java, null),
                    ClassParameter.from(Boolean::class.javaPrimitiveType, false),
                )
            ReflectionHelpers.callInstanceMethod<Unit>(
                receiver,
                "setPendingResult",
                ClassParameter.from(BroadcastReceiver.PendingResult::class.java, pending),
            )
            receiver.onReceive(context, update)
            Thread.sleep(SETTLE_MILLIS)
            assertEquals("${receiver::class.simpleName} arms it", 1, midnightAlarms().size)
        }
    }

    private companion object {
        const val SETTLE_MILLIS = 500L
    }

    @Test
    fun everyWidgetHasItsOwnReceiverClass() {
        assertEquals(6, receivers.map { it::class }.toSet().size)
        receivers.forEach { assertNotNull(it.glanceAppWidget) }
    }
}
