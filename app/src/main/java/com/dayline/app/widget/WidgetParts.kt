package com.dayline.app.widget

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.dayline.app.R
import com.dayline.app.ui.mood.MoodLevels

/** Marks today's mood face (or the dashed circle) of the Mood check-in widget. */
internal const val TODAY_MOOD_TAG = "todayMood"

/** The level of the "Good" face the mood tiles always show. */
internal const val GOOD_LEVEL = 4

/** From this width (about two cells) a tile has room for a label next to its icon. */
internal val LABEL_MIN_WIDTH = 110.dp

/**
 * The designed sizes of Write and Mood (1x1): a cell, two cells wide, and two by two. Glance picks the largest of
 * these that fits the widget, so each launcher size has a layout.
 */
internal val TILE_SIZES =
    setOf(
        DpSize(40.dp, 40.dp),
        DpSize(LABEL_MIN_WIDTH, 40.dp),
        DpSize(LABEL_MIN_WIDTH, 110.dp),
    )

private val TILE_ICON_SIZE = 40.dp
private val TILE_LABEL_SIZE = 14.sp

/** The widget's own surface: the whole widget, in [color], with the system's corner radius. */
internal fun GlanceModifier.widgetSurface(color: ColorProvider): GlanceModifier =
    fillMaxSize().appWidgetBackground().background(color).cornerRadius(R.dimen.widget_corner_radius)

// In level order: index 0 is level 1.
@DrawableRes
private val FACE_DRAWABLES =
    listOf(
        R.drawable.ic_widget_face_1,
        R.drawable.ic_widget_face_2,
        R.drawable.ic_widget_face_3,
        R.drawable.ic_widget_face_4,
        R.drawable.ic_widget_face_5,
    )

@DrawableRes
private fun faceDrawable(level: Int): Int = FACE_DRAWABLES[level - 1]

/** The drawn mood face of [level]: the same shapes and colours as the app's, in light and dark alike. */
@Composable
@GlanceComposable
internal fun WidgetFace(
    level: Int,
    size: Dp,
    description: String?,
    modifier: GlanceModifier = GlanceModifier,
) {
    Image(
        provider = ImageProvider(faceDrawable(level)),
        contentDescription = description,
        modifier = modifier.size(size),
    )
}

/** Today's mood as a widget shows it: the face, or a dashed empty circle for no mood yet. */
@Composable
@GlanceComposable
internal fun TodayMood(
    snapshot: WidgetSnapshot,
    size: Dp,
) {
    val context = LocalContext.current
    val mood = snapshot.todayMood?.let(MoodLevels::of)
    if (mood != null) {
        WidgetFace(
            level = mood.level,
            size = size,
            description = context.getString(R.string.widget_today_mood, context.getString(mood.nameRes)),
            modifier = GlanceModifier.semantics { testTag = TODAY_MOOD_TAG },
        )
    } else {
        Image(
            provider = ImageProvider(R.drawable.widget_face_empty),
            contentDescription = context.getString(R.string.widget_no_mood),
            colorFilter = ColorFilter.tint(WidgetColors.outlineVariant),
            modifier = GlanceModifier.size(size).semantics { testTag = TODAY_MOOD_TAG },
        )
    }
}

/**
 * The content of a 1x1 tile that grows: the icon from [icon], and from two cells wide [label] next to it in
 * [labelColor]. [modifier] carries the surface and the tap.
 */
@Composable
@GlanceComposable
internal fun IconLabelTile(
    label: String,
    labelColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    icon: @Composable (Dp) -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon(TILE_ICON_SIZE)
        if (LocalSize.current.width >= LABEL_MIN_WIDTH) {
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = label,
                style = TextStyle(color = labelColor, fontSize = TILE_LABEL_SIZE, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}
