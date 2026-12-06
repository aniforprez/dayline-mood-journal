package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks

private val MOOD_FACE_SIZE = 40.dp
private val WRITE_ICON_SIZE = 40.dp

/** Mood + write (1x2): today's mood on top, which opens the mood drawer; the write icon below. */
class MoodWriteWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { MoodWriteWidgetContent(it) }
    }
}

class MoodWriteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodWriteWidget()
}

@Composable
@GlanceComposable
internal fun MoodWriteWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val moodDescription = context.getString(R.string.shortcut_mood_long)
    Column(modifier = GlanceModifier.widgetSurface(WidgetColors.surfaceContainer)) {
        // The mood drawer is gated by the app lock like the "Check in mood" shortcut.
        Box(
            modifier =
                GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .clickable(actionStartActivity(DeepLinks.quickMoodIntent(context)))
                    .semantics { contentDescription = moodDescription },
            contentAlignment = Alignment.Center,
        ) {
            TodayMood(snapshot, MOOD_FACE_SIZE)
        }
        Box(
            modifier =
                GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .background(GlanceTheme.colors.primaryContainer)
                    .writeClickable(),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_write),
                contentDescription = null,
                modifier = GlanceModifier.size(WRITE_ICON_SIZE),
            )
        }
    }
}
