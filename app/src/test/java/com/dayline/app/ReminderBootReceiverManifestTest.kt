package com.dayline.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.reminder.ReminderBootReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The boot receiver's manifest entry: only system broadcasts reach it, and each action is a real one. */
@RunWith(RobolectricTestRunner::class)
class ReminderBootReceiverManifestTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun receiversOf(action: String): List<String> =
        context.packageManager
            .queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            .map { it.activityInfo.name }

    @Test
    fun theReceiverIsNotExported() {
        val info =
            context.packageManager.getReceiverInfo(
                android.content.ComponentName(context, ReminderBootReceiver::class.java),
                0,
            )
        assertFalse("another app could make it re-arm the alarm", info.exported)
    }

    @Test
    fun theReceiverListensForTheClockZoneBootAndUpdateBroadcasts() {
        listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
        ).forEach {
            assertTrue("no filter for $it", ReminderBootReceiver::class.java.name in receiversOf(it))
        }
        // The action string the system really sends for a changed clock.
        assertEquals("android.intent.action.TIME_SET", Intent.ACTION_TIME_CHANGED)
    }
}
