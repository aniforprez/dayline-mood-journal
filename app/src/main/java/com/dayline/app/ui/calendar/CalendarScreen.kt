package com.dayline.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.PeriodHeader
import com.dayline.app.ui.common.Stat
import com.dayline.app.ui.common.StatCards
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.TimelineColumn
import com.dayline.app.ui.home.MAX_PIPS
import com.dayline.app.ui.home.Pips
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.theme.Spacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Keeps a snackbar above the + button, which rises above the bar into the content. */
private val SnackbarGap = BottomBarMetrics.BUTTON_PROTRUSION + Spacing.Sm

/** What the Calendar screen can do. */
class CalendarActions(
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onGranularity: (Granularity) -> Unit = {},
    /** A first tap on a day of the month grid selects it. */
    val onSelect: (LocalDate) -> Unit = {},
    /** Tapping the selected day, when it has entries or check-ins, or a day of the week list or the year, opens it. */
    val onOpenDay: (LocalDate) -> Unit = {},
    /** Tapping the selected day, when it has nothing, opens the editor for it, to write about it after the fact. */
    val onNewEntry: (LocalDate) -> Unit = {},
    val onUndoDelete: (DeletedItem) -> Unit = {},
    val onDismissDelete: (DeletedItem) -> Unit = {},
    val timeline: TimelineActions = TimelineActions(),
)

/**
 * Calendar tab: wires [CalendarViewModel] to [CalendarContent]. [onSelectedChange] reports the selected day (the
 * Month's; null on Week and Year), so the + button in the bar can open the editor for it while this tab is shown.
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
    val selected = (state.body as? CalendarBody.Month)?.selected
    LaunchedEffect(selected) { currentOnSelectedChange(selected) }
    val actions =
        remember(viewModel, onOpenDay, onOpenEntry, onNewEntry) {
            CalendarActions(
                onPrevious = { viewModel.previous() },
                onNext = { viewModel.next() },
                onGranularity = { viewModel.setGranularity(it) },
                onSelect = { viewModel.select(it) },
                onOpenDay = onOpenDay,
                onNewEntry = onNewEntry,
                onUndoDelete = { viewModel.undoDelete(it) },
                onDismissDelete = { viewModel.dismissDelete(it) },
                timeline = TimelineActions(onOpenEntry = onOpenEntry, onDelete = { viewModel.delete(it) }),
            )
        }
    CalendarContent(state, pendingDeletions, actions, modifier, firstDay)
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
 * Stateless Calendar, the journal view (no mood emoji or colour on it, except the neutral check-in rows of the
 * Month's timeline): the header (title, Week / Month / Year, the period with its arrows), days written and the
 * entry count, then the period's body. The whole screen is one scrolling list, so a large font or landscape never
 * clips anything. [firstDay] is the first weekday of the year view.
 */
@Suppress("UnstableCollections") // The pending list holds a few items; the state's lists are small.
@Composable
fun CalendarContent(
    state: CalendarUi,
    pendingDeletions: List<DeletedItem>,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
    firstDay: DayOfWeek = firstDayOfWeekFor(LocalConfiguration.current.locales[0]),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    DeletionSnackbars(pendingDeletions, snackbarHostState, actions.onUndoDelete, actions.onDismissDelete)
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            CalendarList(state, actions, timeFormat, firstDay, viewportHeight = maxHeight)
        }
        // In the flow, below the list, so the list gets shorter and the last row never sits under a snackbar. The
        // content runs under the bar, so the gap starts at the bar's top.
        val bottomGap =
            if (snackbarHostState.currentSnackbarData != null) SnackbarGap + LocalBottomBarPadding.current else 0.dp
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.CenterHorizontally).padding(bottom = bottomGap))
    }
}

/** The header, the stats and the period's body, as one scrolling list [viewportHeight] tall. */
@Composable
private fun CalendarList(
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    firstDay: DayOfWeek,
    viewportHeight: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("calendarList"),
        // The bottom padding clears the + button and the bar, which the content draws under.
        contentPadding = PaddingValues(bottom = tabBottomPadding(Spacing.Md)),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        item {
            PeriodHeader(
                title = stringResource(R.string.nav_calendar),
                period = state.period,
                today = state.today,
                canGoNext = state.canGoNext,
                onGranularity = actions.onGranularity,
                onPrevious = actions.onPrevious,
                onNext = actions.onNext,
            )
        }
        item {
            val written =
                Stat(
                    stringResource(R.string.stat_of, state.daysWritten, state.daysCounted),
                    stringResource(R.string.calendar_days_written),
                )
            val entries =
                Stat(
                    state.entryCount.toString(),
                    pluralStringResource(R.plurals.calendar_entries_stat, state.entryCount),
                )
            StatCards(written, entries)
        }
        when (val body = state.body) {
            is CalendarBody.Week -> weekItems(body, state.today, actions)
            is CalendarBody.Month -> monthItems(body, state, actions, timeFormat, minBlockHeight = viewportHeight)
            is CalendarBody.Year -> item { YearBody(body, state, firstDay, actions) }
        }
    }
}

/** The Month's selected day and its timeline, which change together. */
private data class SelectedDay(
    val date: LocalDate,
    val items: List<DayItem>,
)

private fun LazyListScope.monthItems(
    body: CalendarBody.Month,
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    minBlockHeight: Dp,
) {
    item { CalendarGrid(body, state, actions) }
    if (state.loaded && body.selected != null) {
        item(key = "selectedDay") {
            SelectedDayBlock(SelectedDay(body.selected, body.items), timeFormat, actions.timeline, minBlockHeight)
        }
    }
}

/**
 * The selected day's heading and timeline as one block, which slides like a page when the day changes: a later day
 * comes in from the right, an earlier one from the left; with animations off it changes at once. The block is at
 * least [minHeight] (the list's height) tall, so a day with fewer rows, or none, never shortens the list enough to
 * move what is on screen.
 */
@Composable
private fun SelectedDayBlock(
    day: SelectedDay,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    if (!animationsEnabled()) {
        SelectedDayColumn(day, timeFormat, actions, modifier.heightIn(min = minHeight))
        return
    }
    AnimatedContent(
        targetState = day,
        modifier = modifier,
        transitionSpec = {
            val later = targetState.date > initialState.date
            val spec = Motion.spec<IntOffset>(Motion.PAGE_MILLIS)
            slideInHorizontally(spec) { if (later) it else -it } togetherWith
                slideOutHorizontally(spec) { if (later) -it else it } using
                SizeTransform(clip = true) { _, _ -> Motion.spec(Motion.PAGE_MILLIS) }
        },
        // A change to the same day's rows (a delete, an undo) stays in place; only another day slides.
        contentKey = { it.date },
        label = "selectedDay",
    ) { shown ->
        SelectedDayColumn(shown, timeFormat, actions, Modifier.heightIn(min = minHeight))
    }
}

@Composable
private fun SelectedDayColumn(
    day: SelectedDay,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
        SelectedHeading(day.date)
        if (day.items.isEmpty()) {
            EmptySelectedDay()
        } else {
            TimelineColumn(
                items = day.items,
                timeFormat = timeFormat,
                actions = actions,
                rowModifier = Modifier.padding(horizontal = Spacing.Md),
                // The journal view: no mood colours or faces. Check-ins stay as neutral rows.
                moodColors = false,
            )
        }
    }
}

@Composable
private fun CalendarGrid(
    body: CalendarBody.Month,
    state: CalendarUi,
    actions: CalendarActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    MonthGridLayout(body.weeks, CalendarDay::date, Modifier.testTag("calendarGrid")) { day, cellModifier ->
        DayCell(day, body, state, dateFormat, actions, cellModifier)
    }
}

@Composable
private fun DayCell(
    day: CalendarDay,
    body: CalendarBody.Month,
    state: CalendarUi,
    dateFormat: DateTimeFormatter,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    val isToday = day.date == state.today
    val isSelected = day.date == body.selected
    // The selected day may hold only check-ins, which the Day screen shows.
    val hasContent = day.entryCount > 0 || (isSelected && body.items.isNotEmpty())
    val clickLabel =
        stringResource(
            when {
                !isSelected -> R.string.calendar_select_day
                hasContent -> R.string.calendar_open_day
                else -> R.string.calendar_write_entry
            },
        )
    MonthDayCell(
        date = day.date,
        today = state.today,
        isSelected = isSelected,
        info =
            DayCellInfo(
                tag = "calendarDay_${day.date}",
                description = dayDescription(day, dateFormat, isToday),
                clickLabel = clickLabel,
            ),
        // A first tap selects; tapping the selected day opens it: its Day, or the editor if it is empty.
        onClick = {
            when {
                !isSelected -> actions.onSelect(day.date)
                hasContent -> actions.onOpenDay(day.date)
                else -> actions.onNewEntry(day.date)
            }
        },
        modifier = modifier,
    ) {
        // Pips only for entries: a day with none has an empty slot, not the strip's faint dot.
        val colors = MaterialTheme.colorScheme
        Pips(
            count = day.entryCount.coerceAtMost(MAX_PIPS),
            color = if (isToday) colors.onPrimaryContainer else colors.primary,
            faintWhenEmpty = false,
        )
    }
}

/** "Today, Monday, 23 November 2026, 2 entries": what a screen reader says for the cell. */
@Composable
private fun dayDescription(
    day: CalendarDay,
    dateFormat: DateTimeFormatter,
    isToday: Boolean,
): String {
    val description =
        stringResource(
            R.string.calendar_day_description,
            dateFormat.format(day.date),
            pluralStringResource(R.plurals.strip_entries, day.entryCount, day.entryCount),
        )
    return if (isToday) stringResource(R.string.strip_today_prefix, description) else description
}

@Composable
internal fun SelectedHeading(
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
                .padding(horizontal = Spacing.Md, vertical = Spacing.Sm)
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
        modifier = Modifier.padding(horizontal = Spacing.Md, vertical = Spacing.Sm).testTag("emptySelectedDay"),
    )
}
