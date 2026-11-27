package com.dayline.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.theme.Spacing

/** The space left of a row's text, holding its node and the line. */
internal val TimelineGutter = Spacing.Xl

/** Distance from the row's start edge to the middle of the line, and so to the middle of every node. */
internal val TimelineLineCenter = 11.dp

/** A node's slot is as wide as twice [TimelineLineCenter], so whatever it holds is centered on the line. */
internal val TimelineNodeSlot = TimelineLineCenter * 2
private val LineWidth = 2.dp

/** Whether the line continues above and below a row's node. Neither means the only node: no line at all. */
class TimelinePosition(
    val hasAbove: Boolean,
    val hasBelow: Boolean,
)

/** The line and the page behind the nodes, from the theme so they read in light and dark and with dynamic color. */
internal val timelineLineColor: Color
    @Composable get() = MaterialTheme.colorScheme.outline

/**
 * Draws the line through a row, in the gutter: from its top edge when [position] has a node above, else from
 * this row's own node; to its bottom edge when there is a node below, else to this row's node. A row with
 * neither draws nothing. [nodeCenterY] is the node's middle, in pixels from the row's top. The line mirrors
 * in right-to-left layouts. It is only painted, so TalkBack never meets it.
 */
internal fun Modifier.timelineLine(
    position: TimelinePosition,
    color: Color,
    nodeCenterY: () -> Float,
): Modifier =
    drawBehind {
        val centerY = nodeCenterY()
        val top = if (position.hasAbove) 0f else centerY
        val bottom = if (position.hasBelow) size.height else centerY
        if (bottom > top) {
            val inset = TimelineLineCenter.toPx()
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - inset else inset
            drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = LineWidth.toPx())
        }
    }

/** The gutter cell of a row: [content] is centered on the line. */
@Composable
internal fun NodeSlot(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.width(TimelineGutter), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.width(TimelineNodeSlot), contentAlignment = Alignment.Center) { content() }
    }
}

/** A text size that does not grow with the font setting: for glyphs that must fit a fixed-size slot. */
@Composable
internal fun fixedSp(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }

/** The back-filled disc behind a node, so the line never strikes through an emoji or a ring. */
internal fun Modifier.nodeBackdrop(color: Color): Modifier = background(color, CircleShape)
