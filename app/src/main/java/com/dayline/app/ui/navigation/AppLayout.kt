package com.dayline.app.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.window.core.layout.WindowSizeClass
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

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
    /** A fold or hinge that separates or occludes the display, or null: then nothing about the layout changes. */
    val fold: AppFold? = null,
) {
    /** The fold's bounds (window pixels) when it is vertical: a book posture; two-pane screens split here. */
    val bookFold: IntRect?
        get() = fold?.takeIf { it.vertical }?.bounds

    /** The fold's bounds (window pixels) when it is horizontal: a tabletop posture; nothing is laid across it. */
    val tabletopFold: IntRect?
        get() = fold?.takeIf { !it.vertical }?.bounds

    /**
     * A window with room for reading columns and wider panes: at least medium wide and not short. A phone on its side
     * (800 x 360) is not roomy, so its layout stays as it was before tablets were looked at.
     */
    val roomy: Boolean
        get() = widthAtLeastMedium && !heightCompact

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

    override fun equals(other: Any?): Boolean = other is AppLayout && other.sizeClass == sizeClass && other.fold == fold

    override fun hashCode(): Int = 31 * sizeClass.hashCode() + fold.hashCode()

    override fun toString(): String = "AppLayout(wide=$wide, $sizeClass, fold=$fold)"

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

/**
 * A fold or hinge that separates the display into two areas or hides part of it, as the window reports it:
 * [bounds] in window pixels, and whether it runs [vertical]ly (a book: two side-by-side halves) or horizontally (a
 * tabletop: one half above the other).
 */
@Immutable
data class AppFold(
    val bounds: IntRect,
    val vertical: Boolean,
) {
    companion object {
        /** The fold a [FoldingFeature] describes, or null when it neither separates nor occludes (a flat crease). */
        fun from(feature: FoldingFeature): AppFold? {
            val matters = feature.isSeparating || feature.occlusionType == FoldingFeature.OcclusionType.FULL
            val b = feature.bounds
            return if (matters) {
                AppFold(
                    IntRect(b.left, b.top, b.right, b.bottom),
                    vertical = feature.orientation == FoldingFeature.Orientation.VERTICAL,
                )
            } else {
                null
            }
        }
    }
}

/**
 * The layout for a window of [sizeClass] with [fold] in it, on a display of [density] pixels per dp. In a tabletop
 * posture only the half above the fold is used (the screens lay out in that height, so a half of a tall foldable
 * counts as a short window); a book keeps the window's size classes and the screens split at the fold themselves.
 */
internal fun appLayoutFor(
    sizeClass: WindowSizeClass,
    fold: AppFold?,
    density: Float,
): AppLayout {
    val tabletop = fold?.takeIf { !it.vertical }
    val classes =
        if (tabletop == null) {
            sizeClass
        } else {
            WindowSizeClass(sizeClass.minWidthDp, (tabletop.bounds.top / density).toInt().coerceAtLeast(0))
        }
    return AppLayout(classes, fold)
}

/** The layout of the current window; it changes with the window (rotating, resizing, folding). */
@Composable
internal fun rememberAppLayout(): AppLayout {
    val fold = rememberFold()
    return appLayoutFor(currentWindowAdaptiveInfo().windowSizeClass, fold, LocalDensity.current.density)
}

/** The fold the window currently reports (the first that separates or occludes), or null. */
@Composable
private fun rememberFold(): AppFold? {
    val activity = LocalContext.current.findActivity() ?: return null
    val info by
        remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
            .collectAsState(initial = null)
    return info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstNotNullOfOrNull(AppFold::from)
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
