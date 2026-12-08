package com.dayline.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.mood.MoodFace
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import kotlin.math.ceil

private const val FAINT_ALPHA = 0.4f
private val MinTouchTarget = 48.dp
private val HighlightInset = Spacing.Xs

/** With the 4dp highlight inset, the painted highlight's edge lines up with the 16dp text margin. */
private val StripPadding = 12.dp

/** The face is drawn in a slot as tall as the line the emoji had (titleLarge, 28sp). */
private val FaceSlot = 28.dp
private val FaceSize = 26.dp

/**
 * The current week: weekday letter, mood face and entry pips for each day up to [today]. The days after it are
 * plain cells that cannot be tapped. The [selected] day is highlighted (tinted with its mood when it has one); a tap
 * on a day calls [onDayClick] to select it, a long press (or TalkBack's "Set day mood") [onDayLongClick], also for a
 * future day, which the caller answers with a message. Today's weekday letter stays bold. The plan fixes the plain List
 * signature; Kotlin 2's strong skipping already treats it as stable.
 */
@Suppress("UnstableCollections")
@Composable
fun WeekStrip(
    week: List<DayOverview>,
    today: LocalDate,
    selected: LocalDate,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    onDayLongClick: (LocalDate) -> Unit = {},
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val palette = moodPalette()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Seven equal cells fill the width between the start and end padding; when they would be narrower than a
        // touch target, they stay at the minimum and the strip scrolls, starting with today's cell at the end edge.
        // The padding is part of the scrolled content.
        val density = LocalDensity.current
        val count = week.size.coerceAtLeast(1)
        val metrics =
            remember(constraints.maxWidth, density, count) { stripMetrics(constraints.maxWidth, count, density) }
        val scroll = rememberScrollState()
        val todayIndex = week.indexOfFirst { it.date == today }.coerceAtLeast(0)
        LaunchedEffect(scroll) {
            val max = snapshotFlow { scroll.maxValue }.first { it > 0 }
            val todayEnd = with(density) { (metrics.padding * 2 + metrics.cellWidth * (todayIndex + 1)).roundToPx() }
            scroll.scrollTo((todayEnd - constraints.maxWidth).coerceIn(0, max))
        }
        Row(Modifier.testTag("weekStrip").horizontalScroll(scroll).padding(horizontal = metrics.padding)) {
            week.forEach { day ->
                val isToday = day.date == today
                val isSelected = day.date == selected && !day.isFuture
                val date = dateFormat.format(day.date)
                val moodLevel = day.moodLevel?.let { MoodLevels.of(it) }
                val moodText =
                    moodLevel?.let { stringResource(R.string.strip_mood, stringResource(it.nameRes)) }
                        ?: stringResource(R.string.strip_no_mood)
                val description =
                    if (day.isFuture) {
                        stringResource(R.string.strip_future_description, date)
                    } else {
                        stringResource(
                            R.string.strip_day_description,
                            date,
                            moodText,
                            pluralStringResource(R.plurals.strip_entries, day.entryCount, day.entryCount),
                        )
                    }
                DayCell(
                    weekday = day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    moodLevel = moodLevel?.level,
                    pips = day.entryCount,
                    isToday = isToday,
                    moodTint = if (isSelected) moodLevel?.let { palette.of(it.level).soft } else null,
                    description =
                        if (isToday) stringResource(R.string.strip_today_prefix, description) else description,
                    onClick = { onDayClick(day.date) },
                    onLongClick = { onDayLongClick(day.date) },
                    modifier = Modifier.width(metrics.cellWidth),
                    isFuture = day.isFuture,
                    isSelected = isSelected,
                )
            }
        }
    }
}

/** Cell width and start/end padding of the strip. */
internal data class StripMetrics(
    val cellWidth: Dp,
    val padding: Dp,
)

/**
 * Lays out [count] cells in [widthPx], working in whole pixels so rounding can never push the cells below
 * 48dp or make a strip that should fit (7 x 48dp + 2 x 12dp = 360dp) scroll by a pixel. When the cells at their
 * minimum plus the full padding do not fit (less a pixel of rounding per cell), the padding stays at 12dp, the
 * cells stay at 48dp and the strip scrolls. Otherwise the cells share the width; if only rounding is short, the
 * padding gives up those few pixels.
 */
internal fun stripMetrics(
    widthPx: Int,
    count: Int,
    density: Density,
): StripMetrics =
    with(density) {
        val minCellPx = ceil(MinTouchTarget.toPx()).toInt()
        val padPx = StripPadding.roundToPx()
        val spare = widthPx - count * minCellPx
        if (spare < 2 * padPx - count) {
            StripMetrics(minCellPx.toDp(), padPx.toDp())
        } else {
            val usedPad = minOf(padPx, spare / 2)
            StripMetrics(maxOf(minCellPx, (widthPx - 2 * usedPad) / count).toDp(), usedPad.toDp())
        }
    }

@Suppress("LongParameterList") // One cell's look and its two gestures.
@Composable
private fun DayCell(
    weekday: String,
    moodLevel: Int?,
    pips: Int,
    isToday: Boolean,
    moodTint: Color?,
    description: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFuture: Boolean = false,
    isSelected: Boolean = false,
) {
    // The whole cell is the tap target; only the painted highlight (and its ripple) is inset from the cell edges.
    // A tap selects the day; a long press sets its mood (TalkBack: the "Set day mood" action). A future day is not a
    // button: no click action, so TalkBack does not offer it; only its long press is heard, to say why it does nothing.
    val interactionSource = remember { MutableInteractionSource() }
    val setMoodLabel = stringResource(R.string.strip_set_day_mood)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val tappable =
        if (isFuture) {
            Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { currentOnLongClick() }) }
        } else {
            Modifier.combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            )
        }
    Box(
        modifier =
            modifier
                .testTag("weekDay")
                .heightIn(min = MinTouchTarget)
                .then(tappable)
                .semantics {
                    contentDescription = description
                    if (!isFuture) {
                        selected = isSelected
                        customActions =
                            listOf(
                                CustomAccessibilityAction(setMoodLabel) {
                                    onLongClick()
                                    true
                                },
                            )
                    }
                },
    ) {
        // The selected day's cell is tinted with the day's mood when it has one, else the primary container; the text
        // on it is the theme's own text colour for that background.
        val colors = MaterialTheme.colorScheme
        val highlight =
            if (isSelected) {
                CellHighlight(
                    background = moodTint ?: colors.primaryContainer,
                    text = if (moodTint != null) colors.onSurface else colors.onPrimaryContainer,
                )
            } else {
                null
            }
        DayCellContent(weekday, moodLevel, pips, isToday, highlight, interactionSource, isFuture)
    }
}

/** The painted highlight of the selected day's cell, and the colour of the text on it. */
private class CellHighlight(
    val background: Color,
    val text: Color,
)

/** A [highlight] marks the selected day. Today's weekday letter is bold, selected or not. */
@Composable
private fun DayCellContent(
    weekday: String,
    moodLevel: Int?,
    pips: Int,
    isToday: Boolean,
    highlight: CellHighlight?,
    interactionSource: MutableInteractionSource,
    isFuture: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor =
        when {
            highlight != null -> highlight.text
            isFuture -> colors.onSurfaceVariant.copy(alpha = FAINT_ALPHA)
            else -> colors.onSurfaceVariant
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = HighlightInset)
                .testTag("dayHighlight")
                .heightIn(min = MinTouchTarget)
                .clip(RoundedCornerShape(12.dp))
                .background(highlight?.background ?: colors.background)
                .indication(interactionSource, ripple())
                .padding(vertical = Spacing.Sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            text = weekday,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday || highlight != null) FontWeight.Bold else FontWeight.Normal,
            color = contentColor,
            modifier = Modifier.clearAndSetSemantics {},
        )
        // The slot keeps its height without a mood, so the cells line up. The cell's description says the mood.
        Box(Modifier.height(FaceSlot), contentAlignment = Alignment.Center) {
            if (moodLevel != null) MoodFace(moodLevel, FaceSize, decorative = true)
        }
        // Pips use the cell's strongest text colour so they stand out on the highlighted cell too.
        Pips(pips, highlight?.text ?: colors.primary, faintWhenEmpty = !isFuture)
    }
}

/**
 * One pip for one entry, two for two, two and a "+" for three or more, so the row is never wider than three pips.
 * With none, a single faint pip, or, when [faintWhenEmpty] is false, an empty space of the same height so rows
 * still line up. Shared with Calendar.
 */
@Composable
internal fun Pips(
    count: Int,
    color: Color,
    faintWhenEmpty: Boolean = true,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clearAndSetSemantics {},
    ) {
        if (count == 0 && !faintWhenEmpty) Spacer(Modifier.size(6.dp))
        repeat(if (faintWhenEmpty) count.coerceIn(1, 2) else count.coerceAtMost(2)) {
            Box(
                Modifier
                    .testTag("pip")
                    .size(6.dp)
                    .background(if (count == 0) color.copy(alpha = FAINT_ALPHA) else color, CircleShape),
            )
        }
        if (count > 2) {
            Box(
                Modifier.testTag("pipPlus").size(6.dp).drawBehind {
                    val bar = 1.5.dp.toPx()
                    drawRect(color, Offset(0f, (size.height - bar) / 2), Size(size.width, bar))
                    drawRect(color, Offset((size.width - bar) / 2, 0f), Size(bar, size.height))
                },
            )
        }
    }
}
