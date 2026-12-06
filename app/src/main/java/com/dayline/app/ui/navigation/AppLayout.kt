package com.dayline.app.ui.navigation

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.window.core.layout.WindowSizeClass

/**
 * The one decision about how the app is laid out, taken from the window and never from the device type or its
 * orientation. [wide] is true when the window is at least medium wide (600 dp) or compact high (under 480 dp: a
 * phone on its side), and then the app uses its wide layout (a navigation rail, and in later passes two panes);
 * anything else is the portrait phone layout. [sizeClass] is the raw window size class for the rare screen that
 * needs more than that.
 */
@Immutable
class AppLayout(
    val sizeClass: WindowSizeClass,
) {
    val widthAtLeastMedium: Boolean
        get() = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    val heightCompact: Boolean
        get() = !sizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

    val wide: Boolean
        get() = widthAtLeastMedium || heightCompact

    /**
     * The editor's short layout (a side column of 280 dp beside the text box) needs a short window that is also wide
     * enough for it: at least medium wide. A narrow short window (split screen, a small freeform window) keeps the
     * ordinary editor, which scrolls.
     */
    val shortEditor: Boolean
        get() = heightCompact && widthAtLeastMedium

    override fun equals(other: Any?): Boolean = other is AppLayout && other.sizeClass == sizeClass

    override fun hashCode(): Int = sizeClass.hashCode()

    override fun toString(): String = "AppLayout(wide=$wide, $sizeClass)"

    companion object {
        /** A portrait phone (compact wide, medium high), the layout of every screen before Task 18. */
        val Portrait =
            AppLayout(WindowSizeClass(minWidthDp = 0, minHeightDp = WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND))
    }
}

/**
 * The layout of the window the app is in, provided once by [NavGraph] so screens read this and not the size classes.
 * Without a provider (a screen under test on its own) it is the portrait phone layout.
 */
@Suppress("CompositionLocalAllowlist") // One value for the whole app, set once at the top: see above.
val LocalAppLayout = compositionLocalOf { AppLayout.Portrait }

/** The layout of the current window; it changes with the window (rotating, resizing, folding). */
@Composable
internal fun rememberAppLayout(): AppLayout = AppLayout(currentWindowAdaptiveInfo().windowSizeClass)
