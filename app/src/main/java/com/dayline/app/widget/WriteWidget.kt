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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks

private val WRITE_ICON_SIZE = 40.dp

/** Write (1x1): the write icon on a tile; a tap opens the quick-entry drawer for today. */
class WriteWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { WriteWidgetContent() }
    }
}

class WriteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WriteWidget()
}

@Composable
@GlanceComposable
internal fun WriteWidgetContent() {
    Box(
        modifier = GlanceModifier.widgetSurface(GlanceTheme.colors.primaryContainer).writeClickable(),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_write),
            contentDescription = null,
            modifier = GlanceModifier.size(WRITE_ICON_SIZE),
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
