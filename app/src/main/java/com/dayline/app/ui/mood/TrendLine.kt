package com.dayline.app.ui.mood

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.theme.moodPalette
import kotlin.math.roundToInt

private const val LOWEST_LEVEL = 1
private const val HIGHEST_LEVEL = 5

/** A stretch of days in a row that all have a mood: the index of the first (0 is the 1st) and their levels. */
data class TrendRun(
    val startIndex: Int,
    val levels: List<Int>,
)

/**
 * Splits [levels] (one per day, null for a day with no mood) into the runs the line is drawn in. A gap ends a run,
 * so the line never joins across days with no mood. A run of one is a single dot.
 */
fun trendRuns(levels: List<Int?>): List<TrendRun> {
    val runs = mutableListOf<TrendRun>()
    var start = -1
    val current = mutableListOf<Int>()
    levels.forEachIndexed { index, level ->
        if (level == null) {
            if (current.isNotEmpty()) runs += TrendRun(start, current.toList())
            current.clear()
        } else {
            if (current.isEmpty()) start = index
            current += level
        }
    }
    if (current.isNotEmpty()) runs += TrendRun(start, current.toList())
    return runs
}

/** The y of [level] in a plot [height] tall: y grows downwards, so the highest level is 0 and the lowest [height]. */
internal fun trendY(
    level: Int,
    height: Float,
): Float = height * (HIGHEST_LEVEL - level) / (HIGHEST_LEVEL - LOWEST_LEVEL)

/** Where day [index] of [count] sits across a plot [width] wide: the first day at 0, the last at [width]. */
internal fun trendX(
    index: Int,
    count: Int,
    width: Float,
): Float = if (count > 1) width * index / (count - 1) else width / 2

/**
 * The points of each run of [levels] in a plot [width] by [height]: the x of a day follows its index in the month
 * (so a gap leaves a gap), the y follows its level. One list per run, so the line is never drawn across a gap.
 */
@Suppress("UnstableCollections") // One entry per day of a month.
fun trendPoints(
    levels: List<Int?>,
    width: Float,
    height: Float,
): List<List<Offset>> =
    trendRuns(levels).map { run ->
        run.levels.mapIndexed { i, level ->
            Offset(trendX(run.startIndex + i, levels.size, width), trendY(level, height))
        }
    }

/**
 * The period's mood as a line: one point per day (left to right is the first to the last day), higher is better.
 * It breaks at days with no mood and shows no averages. Points and the line between them take the mood colours
 * (a stretch fades from one level's colour to the next). [labels] go under the days that have one. A tap near a
 * point calls [onPointTap] with its index. [description] is what a screen reader says for it, in place of
 * per-point semantics; null (before the period has loaded) says nothing. [plotHeight] is the line's height, without
 * the labels.
 */
@Suppress("UnstableCollections") // One entry per day of a period.
@Composable
fun TrendLine(
    levels: List<Int?>,
    labels: List<String?>,
    description: String?,
    onPointTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    plotHeight: Dp = TrendHeight,
) {
    val palette = moodPalette()
    val guide = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    // The labels only say where to look and sit in a band of a fixed height, so they stop growing with the font.
    val density = LocalDensity.current
    val labelDensity = Density(density.density, density.fontScale.coerceAtMost(1f))
    val currentOnTap by rememberUpdatedState(onPointTap)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(plotHeight + LabelHeight)
            .semantics { description?.let { contentDescription = it } }
            .pointerInput(levels) {
                detectTapGestures { tap ->
                    val radius = DotRadius.toPx()
                    val index = trendIndexAt(tap.x - radius, levels.size, size.width - 2 * radius)
                    if (levels.getOrNull(index) != null) currentOnTap(index)
                }
            },
    ) {
        val radius = DotRadius.toPx()
        val width = size.width - 2 * radius
        val height = plotHeight.toPx() - 2 * radius
        // The dots are drawn around their points, so the plot is inset by their radius.
        translate(left = radius, top = radius) {
            for (level in LOWEST_LEVEL..HIGHEST_LEVEL) {
                val y = trendY(level, height)
                drawLine(guide, Offset(-radius, y), Offset(width + radius, y), strokeWidth = GuideWidth.toPx())
            }
            val stroke = Stroke(LineWidth.toPx(), cap = StrokeCap.Round)
            trendRuns(levels).forEach { run ->
                val points =
                    run.levels.indices.map {
                        Offset(trendX(run.startIndex + it, levels.size, width), trendY(run.levels[it], height))
                    }
                points.zipWithNext().forEachIndexed { i, (from, to) ->
                    val brush =
                        Brush.linearGradient(
                            listOf(palette.of(run.levels[i]).strong, palette.of(run.levels[i + 1]).strong),
                            start = from,
                            end = to,
                        )
                    drawLine(brush, from, to, strokeWidth = stroke.width, cap = stroke.cap)
                }
                points.forEachIndexed { i, p -> drawCircle(palette.of(run.levels[i]).strong, radius, p) }
            }
            labels.forEachIndexed { index, text ->
                if (text == null) return@forEachIndexed
                val layout = measurer.measure(text, labelStyle, softWrap = false, maxLines = 1, density = labelDensity)
                val x = trendLabelX(trendX(index, labels.size, width), layout.size.width.toFloat(), width, radius)
                drawText(layout, labelColor, Offset(x, height + 2 * radius + LabelGap.toPx()))
            }
        }
    }
}

/** The index of the day whose point is nearest [x] in a plot [width] wide, among [count] days. */
internal fun trendIndexAt(
    x: Float,
    count: Int,
    width: Float,
): Int = if (count > 1 && width > 0f) (x / width * (count - 1)).roundToInt().coerceIn(0, count - 1) else 0

/**
 * Where a label [labelWidth] wide starts when it is centered on [centerX] in a plot [plotWidth] wide, drawn around
 * its dots of [radius]: kept inside the canvas, so the first and the last label never hang past the plot.
 */
internal fun trendLabelX(
    centerX: Float,
    labelWidth: Float,
    plotWidth: Float,
    radius: Float,
): Float = (centerX - labelWidth / 2f).coerceIn(-radius, (plotWidth + radius - labelWidth).coerceAtLeast(-radius))

private val LabelHeight = 20.dp
private val LabelGap = 2.dp
private val TrendHeight = 120.dp
private val DotRadius = 4.dp
private val LineWidth = 2.dp
private val GuideWidth = 1.dp
