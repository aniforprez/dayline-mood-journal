package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val ScreenPadding = 16.dp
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
            item { CalendarGrid(state, actions) }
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
                        // Calendar shows no mood colours until its own redesign.
                        moodColors = false,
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
private fun CalendarGrid(
    state: CalendarUi,
    actions: CalendarActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    MonthGridLayout(state.weeks, DayOverview::date, Modifier.testTag("calendarGrid")) { day, cellModifier ->
        DayCell(day, state, dateFormat, actions, cellModifier)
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
    val hasContent = day.entryCount > 0 || day.moodLevel != null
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
                emoji = day.moodLevel?.let { MoodLevels.of(it) }?.emoji,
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
