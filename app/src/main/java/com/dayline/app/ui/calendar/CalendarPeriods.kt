package com.dayline.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.common.YearGrid
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

private val DayColumnWidth = 44.dp
private val RowMinHeight = 48.dp
private val LegendSquare = 10.dp
private val LegendCorner = 2.dp

/** Entry counts at and above this share the darkest shade. */
private const val MOST_SHADED = 3

/** How much of the accent colour a day with one, and with two, entries has. */
private const val ONE_ENTRY_SHARE = 0.3f
private const val TWO_ENTRIES_SHARE = 0.6f

/** The seven days, each with its entries' times and first lines: a page of the journal for the week. */
internal fun LazyListScope.weekItems(
    body: CalendarBody.Week,
    today: LocalDate,
    actions: CalendarActions,
) {
    item {
        val timeFormat = rememberTimeFormatter()
        Column(Modifier.testTag("calendarWeek")) {
            body.days.forEach { day -> WeekDayRow(day, today, timeFormat, actions.onOpenDay) }
        }
    }
}

@Composable
private fun WeekDayRow(
    day: WeekDay,
    today: LocalDate,
    timeFormat: TimeOfDayFormatter,
    onOpenDay: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val isFuture = day.date.isAfter(today)
    val weekday = remember(day.date, locale) { day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) }
    val full =
        remember(day.date, locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(day.date)
        }
    val openLabel = stringResource(R.string.calendar_open_day)
    val nothing = stringResource(R.string.calendar_week_nothing)
    // The whole row is one stop: the date, then what was written (each entry's time and first line) or that
    // nothing was; a day to come has nothing to say.
    val spoken =
        when {
            isFuture -> full
            day.entries.isEmpty() -> "$full, $nothing"
            else -> {
                val written = day.entries.map { "${timeFormat.format(it.time)} ${it.firstLine}" }
                (listOf(full) + written).joinToString(", ")
            }
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = RowMinHeight)
            .testTag("weekDay_${day.date}")
            .clickable(enabled = !isFuture, onClickLabel = openLabel, role = Role.Button) { onOpenDay(day.date) }
            .padding(horizontal = Spacing.Md, vertical = Spacing.Sm)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Column(Modifier.width(DayColumnWidth).clearAndSetSemantics {}) {
            val colors = MaterialTheme.colorScheme
            Text(weekday, style = DaylineType.sectionLabel, color = colors.onSurfaceVariant, maxLines = 1)
            Text(
                day.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = if (day.date == today) colors.primary else colors.onSurface,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
            when {
                isFuture -> Unit
                day.entries.isEmpty() ->
                    Text(
                        stringResource(R.string.calendar_week_nothing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                else -> day.entries.forEach { WeekEntryLine(it, timeFormat) }
            }
        }
    }
}

@Composable
private fun WeekEntryLine(
    entry: WeekEntry,
    timeFormat: TimeOfDayFormatter,
) {
    Row(Modifier.testTag("weekEntry_${entry.id}"), horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        Text(
            timeFormat.format(entry.time),
            style = DaylineType.time,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            entry.firstLine,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The year in squares shaded by the number of entries of the day (0, 1, 2, 3 or more), with its legend. */
@Composable
internal fun YearBody(
    body: CalendarBody.Year,
    state: CalendarUi,
    firstDay: DayOfWeek,
    actions: CalendarActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val shades = rememberShades()
    val dateFormat =
        remember(locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        }
    val firstDayOfYear = state.period.start
    val description = stringResource(R.string.calendar_year_description, firstDayOfYear.year.toString())
    val resources = LocalResources.current
    Column(
        Modifier.testTag("calendarYear").semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        YearGrid(
            rows = body.rows,
            firstDay = firstDay,
            tag = "calendarYearDay",
            colorOf = { day -> shades[body.counts[day].orZero().coerceAtMost(MOST_SHADED)] },
            descriptionOf = { day ->
                val count = body.counts[day].orZero()
                val entries = resources.getQuantityString(R.plurals.strip_entries, count, count)
                resources.getString(R.string.calendar_day_description, dateFormat.format(day), entries)
            },
            onOpenDay = actions.onOpenDay,
        )
        YearLegend(shades)
    }
}

private fun Int?.orZero() = this ?: 0

/** The four shades: nothing, then one, two and three or more entries in more of the primary colour. */
@Composable
private fun rememberShades(): List<Color> {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    return remember(base, accent) {
        listOf(base, lerp(base, accent, ONE_ENTRY_SHARE), lerp(base, accent, TWO_ENTRIES_SHARE), accent)
    }
}

@Suppress("UnstableCollections") // Four colours.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearLegend(shades: List<Color>) {
    FlowRow(
        Modifier.padding(horizontal = Spacing.Md).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.year_legend_none), style = MaterialTheme.typography.labelMedium)
        shades.forEach { Box(Modifier.size(LegendSquare).background(it, RoundedCornerShape(LegendCorner))) }
        Text(stringResource(R.string.calendar_year_legend_more), style = MaterialTheme.typography.labelMedium)
    }
}
