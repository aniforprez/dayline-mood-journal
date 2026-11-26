package com.dayline.app.ui.calendar

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** The emoji a day cell shows (empty when it has none), for tests to read in the unmerged tree. */
internal val CellEmoji = SemanticsPropertyKey<String>("CellEmoji")

private const val FUTURE_ALPHA = 0.38f
private val CellMinHeight = 48.dp
private val GridPadding = 8.dp

/**
 * The month pager shared by the Calendar and Mood screens: the title with a previous and a next button. There is
 * nothing to see after the current month (every day in it is still to come), so Next is off there.
 */
@Composable
internal fun MonthHeader(
    month: YearMonth,
    today: LocalDate,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val title = remember(month, locale) { monthTitle(month, locale) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.calendar_previous_month),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = onNext, enabled = month < YearMonth.from(today)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.calendar_next_month),
            )
        }
    }
}

/** "November 2026" in the user's language and order, with the month name by itself ("yMMMM"). */
internal fun monthTitle(
    month: YearMonth,
    locale: Locale,
): String {
    val format = DateFormat.getInstanceForSkeleton("yMMMM", locale)
    format.timeZone = TimeZone.GMT_ZONE
    val firstMoment = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
    return format.format(Date.from(firstMoment))
}

/**
 * Seven columns that share the width equally, so the grid never scrolls sideways, however narrow the screen,
 * under a row of weekday letters. [weeks] are rows of seven (null for the cells before the 1st and after the last);
 * [cell] draws one day, at the width of a column and at least 48dp tall.
 */
@Suppress("UnstableCollections") // Six rows of seven; strong skipping already treats the list as stable.
@Composable
internal fun <T : Any> MonthGridLayout(
    weeks: List<List<T?>>,
    dateOf: (T) -> LocalDate,
    modifier: Modifier = Modifier,
    cell: @Composable (T, Modifier) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier.fillMaxWidth().padding(horizontal = GridPadding)) {
        WeekdayRow(weeks, dateOf, locale)
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Box(Modifier.weight(1f).heightIn(min = CellMinHeight))
                    } else {
                        cell(day, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** The weekday letters, starting from the weekday of the grid's first column (read off its first date). */
@Suppress("UnstableCollections") // One row of seven.
@Composable
private fun <T : Any> WeekdayRow(
    weeks: List<List<T?>>,
    dateOf: (T) -> LocalDate,
    locale: Locale,
) {
    val firstRow = weeks.firstOrNull() ?: return
    val index = firstRow.indexOfFirst { it != null }
    val firstDay = firstRow[index]?.let { dateOf(it).dayOfWeek.minus(index.toLong()) } ?: return
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        repeat(DAYS_IN_WEEK) {
            Text(
                text = firstDay.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * What a screen says about one day cell: its test [tag], what a screen reader says for the whole cell
 * ([description]; the number and the emoji are hidden from it), the label of its click action, and its mood [emoji]
 * (a blank of the same height when there is none).
 */
internal class DayCellInfo(
    val tag: String,
    val description: String,
    val clickLabel: String,
    val emoji: String?,
)

/**
 * One day of the grid: its number and mood emoji, with [extra] content below, if the screen has any. Today is
 * filled, the selected day outlined, future days faded and disabled.
 */
@Composable
internal fun MonthDayCell(
    date: LocalDate,
    today: LocalDate,
    isSelected: Boolean,
    info: DayCellInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    val isToday = date == today
    val isFuture = date.isAfter(today)
    Box(
        modifier =
            modifier
                .testTag(info.tag)
                .heightIn(min = CellMinHeight)
                .clickable(enabled = !isFuture, onClickLabel = info.clickLabel, role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = info.description
                    selected = isSelected
                },
    ) {
        DayCellContent(date, info.emoji, isToday, isSelected, isFuture, extra)
    }
}

@Composable
private fun DayCellContent(
    date: LocalDate,
    emoji: String?,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    extra: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val contentColor = if (isToday) colors.onPrimaryContainer else colors.onSurface
    val outline = if (isSelected) Modifier.border(BorderStroke(2.dp, colors.primary), shape) else Modifier
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(2.dp)
                .clip(shape)
                .background(if (isToday) colors.primaryContainer else colors.background)
                .then(outline)
                .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = if (isFuture) contentColor.copy(alpha = FUTURE_ALPHA) else contentColor,
            // At a large font in a narrow column the number gives way (ellipsis) rather than wrapping the cell.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            // A no-break space when there is no mood, so the slot keeps its height and the cells line up.
            text = emoji ?: " ",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            // Cleared, so it never reaches the cell's merged node: the cell's description names the mood. The
            // emoji is kept in a custom property that nothing but tests reads.
            modifier = Modifier.clearAndSetSemantics { this[CellEmoji] = emoji.orEmpty() },
        )
        extra()
    }
}
