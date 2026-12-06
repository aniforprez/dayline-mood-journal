package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.dayline.app.R
import com.dayline.app.ui.mood.MoodLevels

private val TODAY_FACE_SIZE = 30.dp
private val FACE_SIZE = 38.dp
private val LABEL_SIZE = 10.5.sp

/** Mood check-in (4x1): today's mood, then five faces; a face adds a check-in for now, with no app launch. */
class MoodWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { MoodWidgetContent(it) }
    }
}

class MoodWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodWidget()
}

@Composable
@GlanceComposable
internal fun MoodWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.widgetSurface(WidgetColors.surfaceContainer).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TodayMood(snapshot, TODAY_FACE_SIZE)
            val label = if (snapshot.locked) R.string.widget_locked else R.string.nav_today
            Text(
                text = context.getString(label),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = LABEL_SIZE),
            )
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.fillMaxHeight().padding(vertical = 12.dp)) {
            Box(
                modifier = GlanceModifier.width(1.dp).fillMaxHeight().background(WidgetColors.outlineVariant),
            ) {}
        }
        Row(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MoodLevels.all.forEach { mood ->
                Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                    val name = context.getString(R.string.home_check_in_as, context.getString(mood.nameRes))
                    WidgetFace(
                        level = mood.level,
                        size = FACE_SIZE,
                        description = name,
                        modifier =
                            GlanceModifier
                                .clickable(
                                    actionRunCallback<CheckInCallback>(
                                        actionParametersOf(CheckInCallback.LEVEL to mood.level),
                                    ),
                                ),
                    )
                }
            }
        }
    }
}
