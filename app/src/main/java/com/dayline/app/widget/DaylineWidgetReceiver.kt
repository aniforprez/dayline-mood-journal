package com.dayline.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.dayline.app.services

/**
 * The receiver of every Dayline widget. Besides what Glance does, it arms the midnight alarm when the first widget is
 * placed and on every update, so a widget that is never touched still rolls over at midnight, also after a
 * force-stop cleared the alarm.
 */
abstract class DaylineWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        context.services.widgetUpdater.armMidnight()
        super.onEnabled(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        context.services.widgetUpdater.armMidnight()
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }
}
