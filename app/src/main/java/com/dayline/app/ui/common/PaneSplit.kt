package com.dayline.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.navigation.LocalAppLayout
import kotlin.math.roundToInt

/** The widest a pane of reading or a grid grows on a big window; a wider pane keeps this and centers it. */
val MainPaneMaxWidth = 640.dp

private const val SIDE_PANE_WIDTH_SHARE = 0.35f

/**
 * The width of a side pane in [available] width: a share of it that grows with the window, but at least [min] (what
 * its content needs), at most [max], and never more than [maxShare] of the width.
 */
fun sidePaneWidth(
    available: Dp,
    min: Dp,
    max: Dp,
    maxShare: Float,
): Dp = minOf((available * SIDE_PANE_WIDTH_SHARE).coerceIn(min, max), available * maxShare)

/** Where a view is in the window (pixels), which is what a fold is reported in. */
@Stable
class WindowSpan {
    var left by mutableIntStateOf(0)
        private set
    var width by mutableIntStateOf(0)
        private set
    var top by mutableIntStateOf(0)
        private set
    var height by mutableIntStateOf(0)
        private set

    /** Put this on the view; [left], [top], [width] and [height] follow it. */
    val modifier: Modifier =
        Modifier.onGloballyPositioned {
            val position = it.positionInWindow()
            left = position.x.roundToInt()
            top = position.y.roundToInt()
            width = it.size.width
            height = it.size.height
        }

    /**
     * How much of the view's bottom is at or below the top edge of the tabletop fold [foldTop] (window pixels): what
     * the view must leave free so nothing is across the fold. Zero without a fold or before the view is placed.
     */
    fun belowFold(foldTop: Int?): Int =
        if (foldTop == null ||
            height == 0
        ) {
            0
        } else {
            (top + height - foldTop).coerceAtLeast(0)
        }
}

@Composable
fun rememberWindowSpan(): WindowSpan = remember { WindowSpan() }

/** How a two-pane screen is divided: the side pane is [side] wide, then [gap] (a hinge) before the main pane. */
@Immutable
class PaneSplit(
    val side: Dp,
    val gap: Dp,
)

/**
 * The split of a two-pane screen over [span]: [preferredSide] wide with no gap, or, in a book posture with the fold
 * inside the screen, the side pane up to the fold (its left edge; in a right-to-left layout the side pane is on the
 * right and starts at the fold's right edge) and the hinge's width as the gap, so nothing is across the hinge.
 */
@Composable
fun rememberPaneSplit(
    span: WindowSpan,
    preferredSide: Dp,
): PaneSplit {
    val fold = LocalAppLayout.current.bookFold
    val density = LocalDensity.current
    // The side pane is the first pane of the row: on the left, or on the right in a right-to-left layout.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val leftPx = fold?.let { it.left - span.left } ?: 0
    val rightPx = fold?.let { span.left + span.width - it.right } ?: 0
    val sidePx = if (rtl) rightPx else leftPx
    val mainPx = if (rtl) leftPx else rightPx
    return if (fold != null && sidePx > 0 && mainPx > 0) {
        with(density) { PaneSplit(sidePx.toDp(), fold.width.toDp()) }
    } else {
        PaneSplit(preferredSide, 0.dp)
    }
}

/**
 * The padding that keeps a one-pane view over [span] off the hinge of a book posture: it takes the larger side of the
 * fold (the right one when they are as large). None without a fold, or when the fold is not inside the view.
 */
@Composable
fun foldSidePadding(span: WindowSpan): PaddingValues {
    val fold = LocalAppLayout.current.bookFold
    val density = LocalDensity.current
    // The fold is in physical pixels, so the padding is too (left and right, whatever the layout direction).
    var left = 0.dp
    var right = 0.dp
    if (fold != null && span.width > 0) {
        val before = fold.left - span.left
        val after = span.left + span.width - fold.right
        with(density) {
            if (after >= before && after > 0) left = (fold.right - span.left).coerceAtLeast(0).toDp()
            if (after < before && before > 0) right = (span.left + span.width - fold.left).coerceAtLeast(0).toDp()
        }
    }
    return PaddingValues.Absolute(left = left, right = right)
}

/**
 * A one-pane screen's content: in a book posture it stays on the larger side of the fold (the end side when they are
 * as large), never across the hinge; in a window with room it stops growing at [MainPaneMaxWidth] and is centered.
 * Anywhere else (a phone, a phone on its side) it is exactly the whole area.
 */
@Composable
fun ReadingColumn(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val layout = LocalAppLayout.current
    val span = rememberWindowSpan()
    Box(modifier.fillMaxSize().then(span.modifier).padding(foldSidePadding(span))) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = if (layout.roomy) MainPaneMaxWidth else Dp.Infinity)
                .fillMaxSize(),
        ) {
            content()
        }
    }
}
