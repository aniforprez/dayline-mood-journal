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

/**
 * The month's mood as a line: one point per day (left to right is the 1st to the last day), higher is better.
 * It breaks at days with no mood and shows no averages. [description] is what a screen reader says for it, in
 * place of per-point semantics.
 */
@Suppress("UnstableCollections") // One entry per day of a month.
@Composable
fun TrendLine(
    levels: List<Int?>,
    description: String,
    modifier: Modifier = Modifier,
) {
    val line = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier
            .fillMaxWidth()
            .height(TrendHeight)
            .semantics { contentDescription = description },
    ) {
        val radius = DotRadius.toPx()
        val left = radius
        val width = size.width - 2 * radius
        val top = radius
        val height = size.height - 2 * radius

        fun x(index: Int) = left + if (levels.size > 1) width * index / (levels.size - 1) else width / 2

        fun y(level: Int) = top + height * (HIGHEST_LEVEL - level) / (HIGHEST_LEVEL - LOWEST_LEVEL)

        for (level in LOWEST_LEVEL..HIGHEST_LEVEL) {
            drawLine(guide, Offset(0f, y(level)), Offset(size.width, y(level)), strokeWidth = GuideWidth.toPx())
        }
        trendRuns(levels).forEach { run ->
            val points = run.levels.mapIndexed { i, level -> Offset(x(run.startIndex + i), y(level)) }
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

private val TrendHeight = 120.dp
private val DotRadius = 4.dp
private val LineWidth = 2.dp
private val GuideWidth = 1.dp
