package com.dayline.app.ui.common

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Every duration of the app's own motion, in one place: 150 to 400 ms with the standard easing. */
object Motion {
    /** A face flying from the mood prompt into its node on the timeline. */
    const val FLIGHT_MILLIS = 400

    /** How long a flight waits for its node to appear on the timeline before giving up. */
    const val NODE_WAIT_MILLIS = 600L

    /** A timeline row growing in, fading out, or sliding to its new place. */
    const val ITEM_MILLIS = 300

    /** A page fading in or out when the screen changes, and the Calendar's selected day when it changes. */
    const val PAGE_MILLIS = 150

    /** A detail page (a day, Search) fading and sliding in from the end side, or back out. */
    const val DETAIL_MILLIS = 200

    /** The selected tab's indicator moving to the new tab. */
    const val TAB_MILLIS = 150

    /** How long the drawer waits for the keyboard to go away before it leaves. */
    const val KEYBOARD_WAIT_MILLIS = 600L

    fun <T> spec(millis: Int): TweenSpec<T> = tween(millis, easing = FastOutSlowInEasing)
}

/**
 * Whether the system plays animations: false when the animator duration scale is 0 ("remove animations"). Compose's
 * own animations already follow that scale; this is for the decisions Compose does not make, such as whether to
 * start a flight at all. Read at each use, so a change takes effect at the next one.
 */
fun systemAnimationsEnabled(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

/** Lets a test decide whether animations are on; null (the default) reads the system setting. */
@Suppress("CompositionLocalAllowlist") // A test hook, never set by the app.
val LocalAnimationsEnabled = compositionLocalOf<(() -> Boolean)?> { null }

/** A function that answers "are animations on?" at the moment it is called. */
@Composable
fun rememberAnimationsEnabled(): () -> Boolean {
    val override = LocalAnimationsEnabled.current
    val context = LocalContext.current
    return remember(override, context) { override ?: { systemAnimationsEnabled(context) } }
}
