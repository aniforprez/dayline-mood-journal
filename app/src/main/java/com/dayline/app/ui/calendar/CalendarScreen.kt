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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.services
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.timelineItems
import com.dayline.app.ui.home.MAX_PIPS
import com.dayline.app.ui.home.Pips
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.navigation.BottomBarMetrics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private const val DAYS_IN_WEEK = 7
private const val FUTURE_ALPHA = 0.38f
private val ScreenPadding = 16.dp
private val CellMinHeight = 48.dp
private val GridPadding = 8.dp
private val SectionGap = 16.dp

/** Keeps a snackbar above the + button, which rises above the bar into the content. */
private val SnackbarGap = BottomBarMetrics.BUTTON_PROTRUSION + 8.dp

/** What the Calendar screen can do. */
class CalendarActions(
    val onPreviousMonth: () -> Unit = {},
    val onNextMonth: () -> Unit = {},
    /** A first tap on a day selects it. */
    val onSelect: (LocalDate) -> Unit = {},
    /** Tapping the selected day, when it has entries, check-ins or a day mood, opens its Day screen. */
    val onOpenDay: (LocalDate) -> Unit = {},
    /** Tapping the selected day, when it has nothing, opens the editor for it, to write about it after the fact. */
    val onNewEntry: (LocalDate) -> Unit = {},
    val onUndoDelete: (DeletedItem) -> Unit = {},
    val onDismissDelete: (DeletedItem) -> Unit = {},
    val timeline: TimelineActions = TimelineActions(),
)

/**
 * Calendar tab: wires [CalendarViewModel] to [CalendarContent]. [onSelectedChange] reports the selected day, so
 * the + button in the bar can open the editor for it while this tab is shown.
 */
@Composable
fun CalendarRoute(
    onOpenDay: (LocalDate) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onNewEntry: (LocalDate) -> Unit,
    onSelectedChange: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
    firstDay: DayOfWeek = firstDayOfWeekFor(LocalConfiguration.current.locales[0]),
    viewModel: CalendarViewModel = viewModel(key = "calendar-$firstDay", factory = rememberFactory(firstDay)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingDeletions by viewModel.pendingDeletions.collectAsStateWithLifecycle()
    val currentOnSelectedChange by rememberUpdatedState(onSelectedChange)
    LaunchedEffect(state.selected) { currentOnSelectedChange(state.selected) }
    val actions =
        remember(viewModel, onOpenDay, onOpenEntry, onNewEntry) {
            CalendarActions(
                onPreviousMonth = { viewModel.previousMonth() },
                onNextMonth = { viewModel.nextMonth() },
                onSelect = { viewModel.select(it) },
                onOpenDay = onOpenDay,
                onNewEntry = onNewEntry,
                onUndoDelete = { viewModel.undoDelete(it) },
                onDismissDelete = { viewModel.dismissDelete(it) },
                timeline = TimelineActions(onOpenEntry = onOpenEntry, onDelete = { viewModel.delete(it) }),
            )
        }
    CalendarContent(state, pendingDeletions, actions, modifier)
}

@Composable
private fun rememberFactory(firstDay: DayOfWeek): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services, firstDay) {
        CalendarViewModel.factory(
            services.repository,
            services.clock,
            services.settingsStore.timelineOrder(),
            firstDay,
        )
    }
}

/**
 * Stateless Calendar: the month pager, the grid, and below it the selected day's timeline. The whole screen is
 * one scrolling list, so a large font or landscape never clips anything. The grid's seven columns share the
 * width and never scroll sideways; cells are at least 48dp tall (a little under 48dp wide on the narrowest
 * phones). A first tap on a day selects it; tapping the selected day opens it.
 */
@Suppress("UnstableCollections") // The pending list holds a few items; the state's lists are small.
@Composable
fun CalendarContent(
    state: CalendarUi,
    pendingDeletions: List<DeletedItem>,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    DeletionSnackbars(pendingDeletions, snackbarHostState, actions.onUndoDelete, actions.onDismissDelete)
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("calendarList"),
            // The bottom padding clears the + button, which rises above the bar into the content.
            contentPadding = PaddingValues(top = 8.dp, bottom = ScreenPadding + BottomBarMetrics.BUTTON_PROTRUSION),
        ) {
            item { MonthHeader(state.month, state.today, actions.onPreviousMonth, actions.onNextMonth) }
            item { MonthGrid(state, actions) }
            if (state.loaded && state.selected != null) {
                item { SelectedHeading(state.selected, Modifier.padding(top = SectionGap)) }
                if (state.selectedItems.isEmpty()) {
                    item { EmptySelectedDay() }
                } else {
                    timelineItems(
                        items = state.selectedItems,
                        timeFormat = timeFormat,
                        actions = actions.timeline,
                        modifier = Modifier.padding(horizontal = ScreenPadding),
                    )
                }
            }
        }
        // In the flow, below the list, so the list gets shorter and the last row never sits under a snackbar.
        val bottomGap = if (snackbarHostState.currentSnackbarData != null) SnackbarGap else 0.dp
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.CenterHorizontally).padding(bottom = bottomGap))
    }
}

@Composable
private fun MonthHeader(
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
        // Nothing to see after the current month: every day in it is still to come.
        IconButton(onClick = onNext, enabled = month < YearMonth.from(today)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.calendar_next_month),
            )
        }
    }
}

/** "November 2026" in the user's language and order, with the month name by itself ("yMMMM"). */
private fun monthTitle(
    month: YearMonth,
    locale: Locale,
): String {
    val format = DateFormat.getInstanceForSkeleton("yMMMM", locale)
    format.timeZone = TimeZone.GMT_ZONE
    val firstMoment = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
    return format.format(Date.from(firstMoment))
}

/** Seven columns that share the width equally, so the grid never scrolls sideways, however narrow the screen. */
@Composable
private fun MonthGrid(
    state: CalendarUi,
    actions: CalendarActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Column(Modifier.fillMaxWidth().padding(horizontal = GridPadding).testTag("calendarGrid")) {
        WeekdayRow(state.weeks, locale)
        state.weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Box(Modifier.weight(1f).heightIn(min = CellMinHeight))
                    } else {
                        DayCell(day, state, dateFormat, actions, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** The weekday letters, starting from the weekday of the grid's first column (read off its first date). */
@Suppress("UnstableCollections") // Six rows of seven; strong skipping already treats the list as stable.
@Composable
private fun WeekdayRow(
    weeks: List<List<DayOverview?>>,
    locale: Locale,
) {
    val firstRow = weeks.firstOrNull() ?: return
    val index = firstRow.indexOfFirst { it != null }
    val firstDay = firstRow[index]?.date?.dayOfWeek?.minus(index.toLong()) ?: return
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

@Composable
private fun DayCell(
    day: DayOverview,
    state: CalendarUi,
    dateFormat: DateTimeFormatter,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    val isToday = day.date == state.today
    val isSelected = day.date == state.selected
    val isFuture = day.date.isAfter(state.today)
    val description = dayDescription(day, dateFormat, isToday)
    val hasContent = day.entryCount > 0 || day.moodLevel != null
    val clickLabel =
        stringResource(
            when {
                !isSelected -> R.string.calendar_select_day
                hasContent -> R.string.calendar_open_day
                else -> R.string.calendar_write_entry
            },
        )
    Box(
        modifier =
            modifier
                .testTag("calendarDay_${day.date}")
                .heightIn(min = CellMinHeight)
                .clickable(enabled = !isFuture, onClickLabel = clickLabel, role = Role.Button) {
                    // A first tap selects; tapping the selected day opens it: its Day, or the editor if it is empty.
                    when {
                        !isSelected -> actions.onSelect(day.date)
                        hasContent -> actions.onOpenDay(day.date)
                        else -> actions.onNewEntry(day.date)
                    }
                }.semantics {
                    contentDescription = description
                    selected = isSelected
                },
    ) {
        DayCellContent(day, isToday, isSelected, isFuture)
    }
}

/** "Today, Monday, 23 November 2026, Good mood, 2 entries": what a screen reader says for the cell. */
@Composable
private fun dayDescription(
    day: DayOverview,
    dateFormat: DateTimeFormatter,
    isToday: Boolean,
): String {
    val mood = day.moodLevel?.let { MoodLevels.of(it) }
    val moodText =
        mood?.let { stringResource(R.string.strip_mood, stringResource(it.nameRes)) }
            ?: stringResource(R.string.strip_no_mood)
    val description =
        stringResource(
            R.string.strip_day_description,
            dateFormat.format(day.date),
            moodText,
            pluralStringResource(R.plurals.strip_entries, day.entryCount, day.entryCount),
        )
    return if (isToday) stringResource(R.string.strip_today_prefix, description) else description
}

/** The date number, mood emoji and entry pips. Today is filled, the selected day outlined, future days faded. */
@Composable
private fun DayCellContent(
    day: DayOverview,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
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
            text = day.date.dayOfMonth.toString(),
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
            text = day.moodLevel?.let { MoodLevels.of(it) }?.emoji ?: " ",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
        // Pips only for entries: a day with none has an empty slot, not the strip's faint dot.
        Pips(
            count = day.entryCount.coerceAtMost(MAX_PIPS),
            color = if (isToday) colors.onPrimaryContainer else colors.primary,
            faintWhenEmpty = false,
        )
    }
}

@Composable
private fun SelectedHeading(
    date: LocalDate,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val text =
        remember(date, locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(date)
        }
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier =
            modifier
                .padding(horizontal = ScreenPadding, vertical = 8.dp)
                .testTag("selectedDate")
                .semantics { heading() },
    )
}

@Composable
private fun EmptySelectedDay() {
    Text(
        text = stringResource(R.string.day_empty_title),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp).testTag("emptySelectedDay"),
    )
}
