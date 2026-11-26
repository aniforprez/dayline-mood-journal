package com.dayline.app.ui.mood

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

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
 * The month's mood as a line: one point per day (left to right is the 1st to the last day), higher is better.
 * It breaks at days with no mood and shows no averages. [description] is what a screen reader says for it, in
 * place of per-point semantics; null (before the month has loaded) says nothing.
 */
@Suppress("UnstableCollections") // One entry per day of a month.
@Composable
fun TrendLine(
    levels: List<Int?>,
    description: String?,
    modifier: Modifier = Modifier,
) {
    val line = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier
            .fillMaxWidth()
            .height(TrendHeight)
            .semantics { description?.let { contentDescription = it } },
    ) {
        val radius = DotRadius.toPx()
        val width = size.width - 2 * radius
        val height = size.height - 2 * radius
        // The dots are drawn around their points, so the plot is inset by their radius.
        translate(left = radius, top = radius) {
            for (level in LOWEST_LEVEL..HIGHEST_LEVEL) {
                val y = trendY(level, height)
                drawLine(guide, Offset(-radius, y), Offset(width + radius, y), strokeWidth = GuideWidth.toPx())
            }
            trendPoints(levels, width, height).forEach { points ->
                if (points.size > 1) {
                    val path = Path()
                    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                    drawPath(
                        path,
                        line,
                        style = Stroke(LineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                points.forEach { drawCircle(line, radius, it) }
            }
        }
    }
}

private val TrendHeight = 120.dp
private val DotRadius = 4.dp
private val LineWidth = 2.dp
private val GuideWidth = 1.dp
