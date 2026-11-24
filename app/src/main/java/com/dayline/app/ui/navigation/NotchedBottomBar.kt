package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Geometry of the notched bar (option A of the approved mockup): a [BAR_HEIGHT] bar with a round cutout in
 * its top edge that holds a [BUTTON_SIZE] + button, two tabs on each side. Unitless numbers are dp.
 */
internal object BottomBarMetrics {
    val BAR_HEIGHT = 80.dp
    val BUTTON_SIZE = 56.dp

    /** Width reserved between the two tab pairs for the cutout. */
    val GAP_WIDTH = 92.dp

    /** The cutout is a circle of this radius, entered through shoulders [SHOULDER_HALF_WIDTH] either side of centre. */
    const val CUTOUT_RADIUS = 40f
    const val SHOULDER_HALF_WIDTH = 38f
    const val SHOULDER_DEPTH = 16f
    const val FLARE_START = 60f
    const val FLARE_CONTROL_NEAR = 46f
    const val FLARE_CONTROL_FAR = 42f
    const val FLARE_CONTROL_DEPTH = 8f

    /** Vertical distance from the bar's top edge down to the cutout (and button) centre. */
    val CENTRE_DEPTH: Float =
        SHOULDER_DEPTH - sqrt(CUTOUT_RADIUS * CUTOUT_RADIUS - SHOULDER_HALF_WIDTH * SHOULDER_HALF_WIDTH)

    /** How far the button's top rises above the bar's top edge. */
    val BUTTON_PROTRUSION: Dp = BUTTON_SIZE / 2 - CENTRE_DEPTH.dp

    /** Distance from the bar's content bottom (above the navigation inset) up to the button's bottom. */
    val BUTTON_BOTTOM_OFFSET: Dp = BAR_HEIGHT - CENTRE_DEPTH.dp - BUTTON_SIZE / 2

    /** Tab labels stop growing here so four of them still fit beside the cutout on a narrow phone. */
    const val MAX_FONT_SCALE = 1.3f
}

/** A rectangle with a circular notch cut into the middle of its top edge. */
internal object NotchedBarShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val d = density.density
        val centreX = size.width / 2
        val radius = BottomBarMetrics.CUTOUT_RADIUS * d
        val centreY = BottomBarMetrics.CENTRE_DEPTH * d
        val shoulder = BottomBarMetrics.SHOULDER_HALF_WIDTH * d
        val shoulderY = BottomBarMetrics.SHOULDER_DEPTH * d
        val flareStart = BottomBarMetrics.FLARE_START * d
        val flareNear = BottomBarMetrics.FLARE_CONTROL_NEAR * d
        val flareFar = BottomBarMetrics.FLARE_CONTROL_FAR * d
        val flareDepth = BottomBarMetrics.FLARE_CONTROL_DEPTH * d
        val startAngle = Math.toDegrees(atan2(shoulderY - centreY, -shoulder).toDouble()).toFloat()
        val endAngle = Math.toDegrees(atan2(shoulderY - centreY, shoulder).toDouble()).toFloat()
        val path =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(centreX - flareStart, 0f)
                cubicTo(centreX - flareNear, 0f, centreX - flareFar, flareDepth, centreX - shoulder, shoulderY)
                arcTo(
                    Rect(Offset(centreX - radius, centreY - radius), Size(radius * 2, radius * 2)),
                    startAngle,
                    endAngle - startAngle,
                    false,
                )
                cubicTo(centreX + flareFar, flareDepth, centreX + flareNear, 0f, centreX + flareStart, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        return Outline.Generic(path)
    }
}

/**
 * The bottom bar: [startTabs] and [endTabs] either side of the notch. The bar's surface runs under the
 * navigation bar (gesture or 3-button) and its tabs sit above it.
 */
@Composable
internal fun NotchedBottomBar(
    startTabs: @Composable RowScope.() -> Unit,
    endTabs: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val cappedDensity = Density(density.density, density.fontScale.coerceAtMost(BottomBarMetrics.MAX_FONT_SCALE))
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = NotchedBarShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        CompositionLocalProvider(LocalDensity provides cappedDensity) {
            Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))) {
                Row(Modifier.fillMaxWidth().height(BottomBarMetrics.BAR_HEIGHT)) {
                    startTabs()
                    Spacer(Modifier.width(BottomBarMetrics.GAP_WIDTH))
                    endTabs()
                }
            }
        }
    }
}

/** The round + button that sits in the bar's cutout. */
@Composable
internal fun NewEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledIconButton(onClick = onClick, modifier = modifier.size(BottomBarMetrics.BUTTON_SIZE)) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_entry))
    }
}
