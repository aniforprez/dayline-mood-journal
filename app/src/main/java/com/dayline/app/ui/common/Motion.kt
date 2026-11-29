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

/** Every duration of the app's own motion, in one place: 300 to 450 ms with the standard easing. */
object Motion {
    /** A face flying from the mood prompt into its node on the timeline. */
    const val FLIGHT_MILLIS = 400

    /** The entry editor's text container morphing into its card. */
    const val MORPH_MILLIS = 400

    /** The editor drawer sliding in and out, and its scrim fading. */
    const val DRAWER_MILLIS = 350

    /** How long a flight waits for its node to appear on the timeline before giving up. */
    const val NODE_WAIT_MILLIS = 600L

    /** A timeline row growing in, fading out, or sliding to its new place. */
    const val ITEM_MILLIS = 300

    /** A page sliding in or out when the screen changes. */
    const val PAGE_MILLIS = 300

    /** The selected tab's indicator moving to the new tab. */
    const val TAB_MILLIS = 200

    /** How long the drawer waits for the keyboard to go away before it leaves. */
    const val KEYBOARD_WAIT_MILLIS = 600L

    /** How long a saved new entry waits for its card to show on the screen below before the drawer just slides. */
    const val CARD_WAIT_MILLIS = 300L

    fun <T> spec(millis: Int): TweenSpec<T> = tween(millis, easing = FastOutSlowInEasing)
}

/**
 * Whether the system plays animations: false when the animator duration scale is 0 ("remove animations"). Compose's
 * own animations already follow that scale; this is for the decisions Compose does not make, such as whether to
 * start a flight or a shared-element morph at all. Read at each use, so a change takes effect at the next one.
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
