package com.dayline.app.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.reminder.ReminderActions
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.quickmood.QuickMoodActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The mood drawer as the widgets open it: its own action, which the lock's gate lets through. */
@RunWith(RobolectricTestRunner::class)
class WidgetActionsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theMoodIntentNamesTheMoodDrawerExplicitlyUnderItsOwnAction() {
        val intent = WidgetActions.moodIntent(context)
        assertEquals(WidgetActions.ACTION_MOOD, intent.action)
        assertEquals(QuickMoodActivity::class.java.name, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
        assertNull("not a link for MainActivity", DeepLinks.parse(intent))
    }

    @Test
    fun itIsNotTheShortcutsActionWhichStaysBehindTheLock() {
        assertNotEquals(DeepLinks.ACTION_QUICK_MOOD, WidgetActions.moodIntent(context).action)
        assertNotEquals(ReminderActions.ACTION_MOOD, WidgetActions.moodIntent(context).action)
    }
}
