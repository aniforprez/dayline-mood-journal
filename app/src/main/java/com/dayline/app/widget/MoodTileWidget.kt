package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.dayline.app.R

/**
 * Mood (1x1, grows to 2x1 and 2x2 with a label): the "Good" face on a tile, which opens the mood drawer without the
 * app lock's gate. It shows no data, so it reads none.
 */
class MoodTileWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(TILE_SIZES)

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { MoodTileWidgetContent() }
    }
}

class MoodTileWidgetReceiver : DaylineWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodTileWidget()
}

@Composable
@GlanceComposable
internal fun MoodTileWidgetContent() {
    val context = LocalContext.current
    IconLabelTile(
        label = context.getString(R.string.widget_check_in_label),
        labelColor = GlanceTheme.colors.onSurface,
        modifier = GlanceModifier.widgetSurface(WidgetColors.surfaceContainer).moodClickable(),
    ) { iconSize ->
        WidgetFace(level = GOOD_LEVEL, size = iconSize, description = null)
    }
}

/** A tap opens the mood drawer outside the app lock's gate ([WidgetActions.moodIntent]); TalkBack hears its name. */
@Composable
@GlanceComposable
internal fun GlanceModifier.moodClickable(): GlanceModifier {
    val context = LocalContext.current
    val description = context.getString(R.string.shortcut_mood_long)
    return clickable(actionStartActivity(WidgetActions.moodIntent(context)))
        .semantics { contentDescription = description }
}
