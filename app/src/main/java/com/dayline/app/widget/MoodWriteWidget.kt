package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.size
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import com.dayline.app.R

internal const val MOOD_WRITE_COLUMN_TAG = "moodWriteColumn"
internal const val MOOD_WRITE_ROW_TAG = "moodWriteRow"

private val ICON_SIZE = 40.dp

// One cell wide and two tall, or two wide and one tall; two by two sits the halves side by side.
private val MOOD_WRITE_SIZES =
    setOf(
        DpSize(40.dp, 110.dp),
        DpSize(LABEL_MIN_WIDTH, 40.dp),
        DpSize(LABEL_MIN_WIDTH, 110.dp),
    )

/**
 * Mood + write (1x2, or 2x1 with the halves side by side): the "Good" face, always the same, which opens the mood
 * drawer without the app lock's gate; and the write icon on `primaryContainer`.
 */
class MoodWriteWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(MOOD_WRITE_SIZES)

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { MoodWriteWidgetContent() }
    }
}

class MoodWriteWidgetReceiver : DaylineWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodWriteWidget()
}

@Composable
@GlanceComposable
internal fun MoodWriteWidgetContent() {
    val surface = GlanceModifier.widgetSurface(WidgetColors.surfaceContainer)
    if (LocalSize.current.width >= LABEL_MIN_WIDTH) {
        Row(modifier = surface.semantics { testTag = MOOD_WRITE_ROW_TAG }) {
            MoodHalf(GlanceModifier.fillMaxHeight().defaultWeight())
            WriteHalf(GlanceModifier.fillMaxHeight().defaultWeight())
        }
    } else {
        Column(modifier = surface.semantics { testTag = MOOD_WRITE_COLUMN_TAG }) {
            MoodHalf(GlanceModifier.fillMaxWidth().defaultWeight())
            WriteHalf(GlanceModifier.fillMaxWidth().defaultWeight())
        }
    }
}

@Composable
@GlanceComposable
private fun MoodHalf(modifier: GlanceModifier = GlanceModifier) {
    Box(modifier = modifier.moodClickable(), contentAlignment = Alignment.Center) {
        WidgetFace(level = GOOD_LEVEL, size = ICON_SIZE, description = null)
    }
}

@Composable
@GlanceComposable
private fun WriteHalf(modifier: GlanceModifier = GlanceModifier) {
    Box(
        modifier = modifier.background(GlanceTheme.colors.primaryContainer).writeClickable(),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_write),
            contentDescription = null,
            modifier = GlanceModifier.size(ICON_SIZE),
        )
    }
}
