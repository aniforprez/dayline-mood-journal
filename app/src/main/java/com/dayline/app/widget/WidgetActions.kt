package com.dayline.app.widget

import android.content.Context
import android.content.Intent
import com.dayline.app.ui.quickmood.QuickMoodActivity

/**
 * The mood drawer as the home screen widgets open it. The drawer only writes a check-in and shows nothing of the
 * journal, so this action, unlike the "Check in mood" shortcut's, is outside the app lock's gate (like the reminder's
 * mood action). The activity is not exported, so only the app can fire it, and the widgets wrap the intent in an
 * immutable PendingIntent with an explicit component.
 */
object WidgetActions {
    const val ACTION_MOOD = "com.dayline.app.action.WIDGET_MOOD"

    fun moodIntent(context: Context): Intent = Intent(ACTION_MOOD).setClass(context, QuickMoodActivity::class.java)
}
