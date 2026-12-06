package com.dayline.app.widget

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import androidx.glance.unit.ColorProvider
import com.dayline.app.R
import com.dayline.app.ui.mood.MoodLevels

/** Marks today's mood face, so that a test can tell it from the lock that replaces it. */
internal const val TODAY_MOOD_TAG = "todayMood"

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

/**
 * Today's mood as a widget shows it: the face; a dashed empty circle for no mood yet; or, while the app lock is on,
 * a lock that says nothing of the journal.
 */
@Composable
@GlanceComposable
internal fun TodayMood(
    snapshot: WidgetSnapshot,
    size: Dp,
) {
    val context = LocalContext.current
    val mood = snapshot.todayMood?.let(MoodLevels::of)
    when {
        snapshot.locked ->
            Image(
                provider = ImageProvider(R.drawable.ic_widget_lock),
                contentDescription = context.getString(R.string.widget_locked),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(size * LOCK_SCALE),
            )
        mood != null ->
            WidgetFace(
                level = mood.level,
                size = size,
                description = context.getString(R.string.widget_today_mood, context.getString(mood.nameRes)),
                modifier = GlanceModifier.semantics { testTag = TODAY_MOOD_TAG },
            )
        else ->
            Image(
                provider = ImageProvider(R.drawable.widget_face_empty),
                contentDescription = context.getString(R.string.widget_no_mood),
                colorFilter = ColorFilter.tint(WidgetColors.outlineVariant),
                modifier = GlanceModifier.size(size).semantics { testTag = TODAY_MOOD_TAG },
            )
    }
}

// The lock glyph is drawn a little smaller than a face, as in the mockup (22 against 30).
private const val LOCK_SCALE = 0.73f
