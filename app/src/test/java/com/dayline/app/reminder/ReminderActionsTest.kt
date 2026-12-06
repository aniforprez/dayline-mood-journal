package com.dayline.app.reminder

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainActivity
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.quickentry.QuickEntryActivity
import com.dayline.app.ui.quickmood.QuickMoodActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The reminder's two actions: both open a drawer, and neither carries a text box. */
@RunWith(RobolectricTestRunner::class)
class ReminderActionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications
        get() = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        postReminderNotification(context)
    }

    private fun shown(): Notification = notifications.allNotifications.single()

    private fun action(title: String) = shown().actions.single { it.title == title }

    @Test
    fun reminderOffersWriteAndMoodActionsAndNeitherHasATextBox() {
        assertEquals(listOf("Write", "How are you feeling?"), shown().actions.map { it.title.toString() })
        assertTrue(shown().actions.all { it.remoteInputs.isNullOrEmpty() })
    }

    @Test
    fun bothActionsNeedAnUnlockedPhone() {
        assertTrue(shown().actions.all { it.isAuthenticationRequired })
    }

    @Test
    fun writeActionIsAnImmutableOpenOfTheQuickEntryDrawerMarkedAsTheReminders() {
        val pending = shadowOf(action("Write").actionIntent)
        assertTrue(pending.isActivity)
        assertEquals(QuickEntryActivity::class.java.name, pending.savedIntent.component?.className)
        assertEquals(ReminderActions.ACTION_WRITE, pending.savedIntent.action)
        assertNotEquals(0, pending.flags and PendingIntent.FLAG_IMMUTABLE)
    }

    @Test
    fun theWriteIntentIsNotTheShortcutsAndTheTilesIntent() {
        assertNotEquals(DeepLinks.quickEntryIntent(context).action, ReminderActions.writeIntent(context).action)
    }

    @Test
    fun moodActionIsAnImmutableOpenOfTheQuickMoodSheet() {
        val pending = shadowOf(action("How are you feeling?").actionIntent)
        assertTrue(pending.isActivity)
        assertEquals(QuickMoodActivity::class.java.name, pending.savedIntent.component?.className)
        assertNotEquals(0, pending.flags and PendingIntent.FLAG_IMMUTABLE)
    }

    @Test
    fun theTwoActionsAreDistinctPendingIntents() {
        assertNotEquals(
            shadowOf(action("Write").actionIntent).requestCode,
            shadowOf(action("How are you feeling?").actionIntent).requestCode,
        )
    }

    @Test
    fun tappingTheBodyStillOpensTheEditorForToday() {
        val pending = shadowOf(shown().contentIntent)
        assertEquals(MainActivity::class.java.name, pending.savedIntent.component?.className)
        assertEquals(DeepLinkRequest.NewEntry(), DeepLinks.parse(pending.savedIntent))
    }
}
