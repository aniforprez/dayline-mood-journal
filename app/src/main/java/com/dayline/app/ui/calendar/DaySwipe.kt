package com.dayline.app.ui.calendar

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.rememberAnimationsEnabled
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.sign

/** A drag of more than this share of the width changes the day when let go. */
private const val COMMIT_FRACTION = 0.33f

/** A fling faster than this (dp per second) changes the day however short the drag was. */
private const val FLING_DP_PER_SECOND = 600

/** The date a block showed last, to tell how far the day moved. */
private class ShownDate(
    var date: LocalDate?,
)

/**
 * What the Calendar's day section needs to be swiped from day to day: [gestures] for the section, and [translation],
 * how far to move its content sideways (read where it is drawn, so a drag only redraws). [neighbourStep] is -1 or 1
 * while a drag (or the slide away after it) shows the day before or after beside the chosen one, else 0.
 */
internal class DaySwipe(
    val gestures: Modifier,
    val translation: () -> Float,
    val neighbourStep: () -> Int,
)

/**
 * Swiping the chosen day, like Home's day pager: the day follows the finger and, let go past a third of the width or
 * with a fling, slides away while [onShowDay] is told the neighbouring day (the one before, or the one after if it
 * is not after [today]; right-to-left mirrors the directions). The new day then slides in from the opposite side,
 * which is also what a change to the neighbouring day from elsewhere (a tap on the grid) does; a change of more than
 * one day does not slide, it leaves the content in place for the caller to fade. Animations off: no slide at all.
 * Nothing swipes while [date] is null (no day chosen).
 */
@Composable
internal fun rememberDaySwipe(
    date: LocalDate?,
    today: LocalDate,
    onShowDay: (LocalDate) -> Unit,
): DaySwipe {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val animationsEnabled = rememberAnimationsEnabled()
    val currentDate by rememberUpdatedState(date)
    val currentToday by rememberUpdatedState(today)
    val show by rememberUpdatedState(onShowDay)
    var width by remember { mutableIntStateOf(1) }
    val offset = remember { mutableFloatStateOf(0f) }
    // Which way the finger moves to reach the day after: towards the start side, which is left unless mirrored.
    val towardNext = if (rtl) 1f else -1f

    val previewing = remember { mutableStateOf(false) }
    val neighbourStep = remember { derivedStateOf { previewStep(previewing.value, offset.floatValue, towardNext) } }

    val shown = remember { ShownDate(date) }
    SideEffect {
        // Set before the frame is drawn, so the new day never shows in place for a frame before it slides in.
        val before = shown.date
        if (before != date) {
            shown.date = date
            // A day that was already beside the dragged one is in place; one from elsewhere slides in.
            val slides = !previewing.value && animationsEnabled() && before != null && date != null
            offset.floatValue = if (slides) slideStart(before, date, towardNext, width) else 0f
            previewing.value = false
        }
    }
    LaunchedEffect(date) { offset.glideTo(0f) }

    val dragState =
        rememberDraggableState { delta ->
            val range = dragRange(currentDate, currentToday, width, towardNext)
            offset.floatValue = (offset.floatValue + delta).coerceIn(range)
            previewing.value = true
        }
    val flingPx = with(density) { FLING_DP_PER_SECOND.dp.toPx() }
    val gestures =
        Modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val finger = sign(offset.floatValue)
                    val day = currentDate
                    if (day != null && commits(offset.floatValue, velocity, width, flingPx)) {
                        if (animationsEnabled()) offset.glideTo(finger * width)
                        show(day.plusDays(if (finger == towardNext) 1 else -1))
                    } else {
                        offset.glideTo(0f)
                        previewing.value = false
                    }
                },
            )
    return DaySwipe(gestures, { offset.floatValue }, { neighbourStep.value })
}

/** The day the drag shows beside the chosen one: after it when the finger moves [towardNext], before it otherwise. */
private fun previewStep(
    dragging: Boolean,
    offset: Float,
    towardNext: Float,
): Int =
    when {
        !dragging || offset == 0f -> 0
        sign(offset) == towardNext -> 1
        else -> -1
    }

/** How far the content may be dragged: a width either way, but not towards the day after [today] (or no day). */
private fun dragRange(
    day: LocalDate?,
    today: LocalDate,
    width: Int,
    towardNext: Float,
): ClosedFloatingPointRange<Float> {
    val nextLimit = if (day != null && day.isBefore(today)) width.toFloat() else 0f
    val previousLimit = if (day != null) width.toFloat() else 0f
    return if (towardNext > 0) -previousLimit..nextLimit else -nextLimit..previousLimit
}

/** Where a day that replaces [before] starts, so that it slides in from the side it is on, in pixels. */
private fun slideStart(
    before: LocalDate?,
    date: LocalDate?,
    towardNext: Float,
    width: Int,
): Float {
    val step = if (before != null && date != null) ChronoUnit.DAYS.between(before, date) else 0L
    return if (abs(step) == 1L) -towardNext * sign(step.toFloat()) * width else 0f
}

/** Whether letting go at [offset] with [velocity] changes the day: far enough, or a fling the way it is dragged. */
private fun commits(
    offset: Float,
    velocity: Float,
    width: Int,
    flingPx: Float,
): Boolean {
    val finger = sign(offset)
    val far = abs(offset) > width * COMMIT_FRACTION
    val flung = sign(velocity) == finger && abs(velocity) > flingPx
    return finger != 0f && (far || flung)
}

private suspend fun MutableFloatState.glideTo(target: Float) {
    if (floatValue == target) return
    animate(floatValue, target, animationSpec = Motion.spec(Motion.DETAIL_MILLIS)) { value, _ -> floatValue = value }
}
