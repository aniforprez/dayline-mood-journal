package com.dayline.app.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.R
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** The debug-only test reminder: the real notification, at once, without using up the day's reminder. */
@RunWith(RobolectricTestRunner::class)
class TestReminderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore
    private val notifications
        get() = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = SettingsStore(createSettingsDataStore(File(folder.root, "s.preferences_pb"), scope))
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun aTestReminderPostsTheReminderWithBothActions() {
        postReminderNotification(context)
        val shown = notifications.allNotifications.single()
        assertEquals(
            context.getString(R.string.reminder_title),
            shown.extras.getCharSequence(android.app.Notification.EXTRA_TITLE),
        )
        assertEquals(
            listOf(context.getString(R.string.reminder_action_write), context.getString(R.string.reminder_action_mood)),
            shown.actions.map { it.title.toString() },
        )
    }

    @Test
    fun aTestReminderLeavesTheDaysReminderToFireAsUsual() {
        runBlocking { store.setReminderMinuteOfDay(20 * 60) }
        postReminderNotification(context)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()
        runBlocking { ReminderFirer(context, store, ReminderScheduler(context, store, clock), clock).fire() }
        assertEquals(1, notifications.allNotifications.size)
        assertEquals("2026-11-23", runBlocking { store.settings().first().reminderLastFired })
    }
}
