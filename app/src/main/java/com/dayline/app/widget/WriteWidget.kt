package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks

/**
 * Write (1x1, grows to 2x1 and 2x2 with a label): the write icon on a tile; a tap opens the quick-entry drawer for
 * today.
 */
class WriteWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(TILE_SIZES)

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { WriteWidgetContent() }
    }
}

class WriteWidgetReceiver : DaylineWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WriteWidget()
}

@Composable
@GlanceComposable
internal fun WriteWidgetContent() {
    val context = LocalContext.current
    IconLabelTile(
        label = context.getString(R.string.widget_write_button),
        labelColor = GlanceTheme.colors.onPrimaryContainer,
        modifier = GlanceModifier.widgetSurface(GlanceTheme.colors.primaryContainer).writeClickable(),
    ) { iconSize ->
        Image(
            provider = ImageProvider(R.drawable.ic_widget_write),
            contentDescription = null,
            modifier = GlanceModifier.size(iconSize),
        )
    }
}

/** A tap opens the quick-entry drawer, behind the app lock like the shortcut and the tile; TalkBack hears its name. */
@Composable
@GlanceComposable
internal fun GlanceModifier.writeClickable(): GlanceModifier {
    val context = LocalContext.current
    val description = context.getString(R.string.new_entry)
    return clickable(actionStartActivity(DeepLinks.quickEntryIntent(context)))
        .semantics { contentDescription = description }
}
