package com.dayline.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.dayline.app.ui.theme.Spacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val SquareGap = 3.dp
private val WeekGap = 12.dp
private val MaxSquare = 20.dp
private val SquareCorner = 3.dp

/** The month name column is as wide as this many text sizes (which do not grow with the font size). */
private const val LABEL_WIDTH_IN_EMS = 3.5f
private const val GAPS_IN_A_WEEK = DAYS_IN_WEEK - 1
private val LabelSize = 11.sp

/**
 * The year as squares, two weeks to a row (layout C): a column of month names (on the row where a month starts),
 * then 7 squares, a gap and 7 more, under a row of weekday letters. The squares share the width so all 14 fit at
 * 320 dp; a blank is a day outside the year or after today, and is not tappable. [colorOf] colours a day,
 * [descriptionOf] is what a screen reader says for it, and a tap calls [onOpenDay]. Squares are tagged
 * "[tag]_<date>".
 */
@Suppress("UnstableCollections", "LongParameterList") // About 27 rows of 14.
@Composable
fun YearGrid(
    rows: List<YearRow>,
    firstDay: DayOfWeek,
    tag: String,
    colorOf: (LocalDate) -> Color,
    descriptionOf: (LocalDate) -> String,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val labelWidth = LabelSize.value.dp * LABEL_WIDTH_IN_EMS
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = Spacing.Md)) {
        // The name column and its gap, the gap between the weeks (its own gaps included), and the gaps in each week.
        val fixed = labelWidth + SquareGap + WeekGap + SquareGap * (GAPS_IN_A_WEEK * WEEKS_PER_ROW)
        val square = min(MaxSquare, ((maxWidth - fixed) / (DAYS_IN_WEEK * WEEKS_PER_ROW)).coerceAtLeast(0.dp))
        Column(verticalArrangement = Arrangement.spacedBy(SquareGap)) {
            WeekdayLetters(firstDay, labelWidth, square, locale)
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SquareGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonthName(row, labelWidth, locale)
                    row.cells.chunked(DAYS_IN_WEEK).forEachIndexed { index, week ->
                        if (index > 0) Spacer(Modifier.width(WeekGap - SquareGap * 2))
                        Row(horizontalArrangement = Arrangement.spacedBy(SquareGap)) {
                            week.forEach { day -> Square(day, square, tag, colorOf, descriptionOf, onOpenDay) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthName(
    row: YearRow,
    width: Dp,
    locale: Locale,
) {
    // Said by the squares and the year's description, not by a label that is only where to look.
    CompositionLocalProvider(LocalDensity provides labelDensity()) {
        Text(
            text = row.monthStart?.getDisplayName(TextStyle.SHORT, locale).orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier =
                Modifier.width(width).clearAndSetSemantics {
                    // Only a tag, for tests: nothing is said.
                    row.monthStart?.let { testTag = "yearMonth_$it" }
                },
        )
    }
}

/**
 * The month names and weekday letters only say where to look, and the squares must all fit at 320 dp, so these
 * labels stop growing with the font size (as the bottom bar's do); everything else on the screen follows it.
 */
@Composable
private fun labelDensity(): Density {
    val density = LocalDensity.current
    return Density(density.density, density.fontScale.coerceAtMost(1f))
}

@Composable
private fun WeekdayLetters(
    firstDay: DayOfWeek,
    labelWidth: Dp,
    square: Dp,
    locale: Locale,
) {
    val letters =
        remember(firstDay, locale) {
            (0 until DAYS_IN_WEEK).map { firstDay.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale) }
        }
    Row(
        Modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(SquareGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(labelWidth))
        repeat(WEEKS_PER_ROW) { week ->
            if (week > 0) Spacer(Modifier.width(WeekGap - SquareGap * 2))
            Row(horizontalArrangement = Arrangement.spacedBy(SquareGap)) {
                CompositionLocalProvider(LocalDensity provides labelDensity()) {
                    letters.forEach {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.width(square),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Square(
    day: LocalDate?,
    size: Dp,
    tag: String,
    colorOf: (LocalDate) -> Color,
    descriptionOf: (LocalDate) -> String,
    onOpenDay: (LocalDate) -> Unit,
) {
    if (day == null) {
        Spacer(Modifier.size(size))
        return
    }
    val description = descriptionOf(day)
    Spacer(
        Modifier
            .size(size)
            .testTag("${tag}_$day")
            .clip(RoundedCornerShape(SquareCorner))
            .background(colorOf(day))
            .clickable(role = Role.Button, onClick = { onOpenDay(day) })
            .semantics { contentDescription = description },
    )
}
