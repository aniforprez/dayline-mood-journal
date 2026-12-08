package com.dayline.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
import com.dayline.app.ui.common.TwoPane
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.TimelineColumn
import com.dayline.app.ui.home.Pips
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.theme.Spacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.sign

/** Keeps a snackbar above the + button, which rises above the bar into the content. */
private val SnackbarGap = BottomBarMetrics.BUTTON_PROTRUSION + Spacing.Sm

/** The items before the selected day's block (header, stats, grid), each followed by one list spacing. */
private const val ITEMS_ABOVE_BLOCK = 3

/** What the Calendar screen can do. */
class CalendarActions(
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onGranularity: (Granularity) -> Unit = {},
    /** A first tap on a day of the month grid selects it. */
    val onSelect: (LocalDate) -> Unit = {},
    /** Swiping to a neighbouring day, or the Today button: the day becomes the chosen one, and the period follows. */
    val onShowDay: (LocalDate) -> Unit = {},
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
    firstDay: DayOfWeek = currentFirstDay(),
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
                onShowDay = { viewModel.showDay(it) },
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
    firstDay: DayOfWeek = currentFirstDay(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    DeletionSnackbars(pendingDeletions, snackbarHostState, actions.onUndoDelete, actions.onDismissDelete)
    val wide = LocalAppLayout.current.wide
    Box(modifier.fillMaxSize()) {
        if (wide) {
            // Two panes: the header and the stats stay on the left, the body scrolls on the right.
            TwoPane(
                side = {
                    CalendarHeader(state, actions)
                    Spacer(Modifier.height(Spacing.Sm))
                    CalendarStats(state, stacked = true)
                },
                main = {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        CalendarList(state, actions, timeFormat, firstDay, viewportHeight = maxHeight, wide = true)
                    }
                },
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                CalendarList(state, actions, timeFormat, firstDay, viewportHeight = maxHeight, wide = false)
            }
        }
        // Floats over the list, so a bar never changes the list's size or scroll; the gap starts at the bar's top.
        SnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).padding(bottom = SnackbarGap + LocalBottomBarPadding.current),
        )
    }
}

@Composable
private fun CalendarHeader(
    state: CalendarUi,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    // Today is offered when the screen is on another period, or (the Month) when another day than today is chosen.
    val chosen = (state.body as? CalendarBody.Month)?.selected
    val offToday = state.today !in state.period || (state.body is CalendarBody.Month && chosen != state.today)
    PeriodHeader(
        title = stringResource(R.string.nav_calendar),
        period = state.period,
        today = state.today,
        canGoNext = state.canGoNext,
        onGranularity = actions.onGranularity,
        onPrevious = actions.onPrevious,
        onNext = actions.onNext,
        modifier = modifier,
        onToday = if (offToday) ({ actions.onShowDay(state.today) }) else null,
    )
}

@Composable
private fun CalendarStats(
    state: CalendarUi,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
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
    StatCards(written, entries, modifier, stacked)
}

/**
 * The header, the stats and the period's body, as one scrolling list [viewportHeight] tall. In the [wide] layout the
 * header and the stats are in the side pane, and the list holds only the body.
 */
@Composable
private fun CalendarList(
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    firstDay: DayOfWeek,
    viewportHeight: Dp,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    // The bottom padding clears the + button and the bar, which the content draws under.
    val bottomPadding = tabBottomPadding(Spacing.Md)
    // The measured heights of the items above the selected day's block; the last value stays while they scroll away.
    var headerPx by remember { mutableIntStateOf(0) }
    var statsPx by remember { mutableIntStateOf(0) }
    var gridPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val measured = gridPx > 0 && (wide || (headerPx > 0 && statsPx > 0))
    val minBlockHeight =
        if (measured) {
            // In whole pixels, rounded the way the layout rounds each of them, so the content fits to the pixel.
            with(density) {
                val above = if (wide) 0 else headerPx + statsPx
                val items = if (wide) 1 else ITEMS_ABOVE_BLOCK
                val left =
                    viewportHeight.roundToPx() - above - gridPx -
                        Spacing.Md.roundToPx() * items - bottomPadding.roundToPx()
                left.coerceAtLeast(0).toDp()
            }
        } else {
            0.dp
        }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("calendarList"),
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        if (!wide) {
            item { CalendarHeader(state, actions, Modifier.onSizeChanged { headerPx = it.height }) }
            item { CalendarStats(state, Modifier.onSizeChanged { statsPx = it.height }) }
        }
        when (val body = state.body) {
            is CalendarBody.Week -> weekItems(body, state.today, actions)
            is CalendarBody.Month ->
                monthItems(body, state, actions, timeFormat, minBlockHeight) { gridPx = it }
            is CalendarBody.Year -> item { YearBody(body, state, firstDay, actions) }
        }
    }
}

/** The Month's selected day and its timeline, which change together. */
private data class SelectedDay(
    val date: LocalDate,
    val items: List<DayItem>,
    /** The days beside it, which a swipe shows beside the dragged day. */
    val neighbours: Map<LocalDate, List<DayItem>> = emptyMap(),
)

private fun LazyListScope.monthItems(
    body: CalendarBody.Month,
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    minBlockHeight: Dp,
    onGridHeight: (Int) -> Unit,
) {
    item { CalendarGrid(body, state, actions, Modifier.onSizeChanged { onGridHeight(it.height) }) }
    if (state.loaded) {
        item(key = "selectedDay") {
            val day = body.selected?.let { SelectedDay(it, body.items, body.neighbours) }
            SelectedDayBlock(day, state.today, timeFormat, actions, minBlockHeight)
        }
    }
}

/**
 * The selected day's heading and timeline as one block, which can be swiped to the next or the previous day (see
 * [rememberDaySwipe]). A change of one day slides; any other change (a far day tapped in the grid, Today, another
 * period, where the day appears or goes) fades like a page ([Motion.PAGE_MILLIS]) with the heading staying where it
 * is. With animations off it changes at once. The block is at least [minHeight] tall: the space left in the list's
 * viewport below the header, the stats and the grid (and the list's spacing and bottom padding). A short or empty day
 * then fills the screen exactly and the list cannot scroll; a long day scrolls to its last row and the bottom
 * padding, no further. Changing to a shorter day shortens the content, which the size transition eases while the
 * list settles at the nearest valid scroll position (2026-12-05, user; it was a whole viewport, which let everything
 * scroll off the top). [day] is null when no day of the shown period is chosen: the block is then empty.
 */
@Composable
private fun SelectedDayBlock(
    day: SelectedDay?,
    today: LocalDate,
    timeFormat: TimeOfDayFormatter,
    actions: CalendarActions,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val swipe = rememberDaySwipe(day?.date, today, actions.onShowDay)
    val content = Modifier.graphicsLayer { translationX = swipe.translation() }
    Box(modifier.testTag("selectedDayBlock").dayActions(day, today, actions.onShowDay).then(swipe.gestures)) {
        if (!animationsEnabled()) {
            SelectedDayContent(day, timeFormat, actions.timeline, minHeight, content)
        } else {
            AnimatedContent(
                targetState = day,
                modifier = content,
                transitionSpec = {
                    val step = daysBetween(initialState?.date, targetState?.date)
                    if (step == 1L) {
                        // The swipe or the day's slide moves it; nothing else changes.
                        EnterTransition.None togetherWith ExitTransition.None using null
                    } else {
                        fadeIn(Motion.spec(Motion.PAGE_MILLIS)) togetherWith
                            fadeOut(Motion.spec(Motion.PAGE_MILLIS)) using
                            SizeTransform(clip = true) { _, _ -> Motion.spec(Motion.PAGE_MILLIS) }
                    }
                },
                // A change to the same day's rows (a delete, an undo) stays in place; only another day changes.
                contentKey = { it?.date },
                label = "selectedDay",
            ) { shown ->
                // The day just replaced by its neighbour is not kept for the transition's last frame: with the slide
                // over (offset 0) it would show in place for that frame, the flash of the old day.
                val replaced = shown?.date != day?.date && daysBetween(shown?.date, day?.date) == 1L
                if (!replaced) SelectedDayContent(shown, timeFormat, actions.timeline, minHeight)
            }
        }
        // While it is dragged, the day it is heading for waits one width away on the side the day is moving from.
        val besideDate = day?.date?.plusDays(swipe.neighbourStep().toLong())
        val beside = besideDate?.let { day.neighbours[it] }
        if (besideDate != null && beside != null) {
            SelectedDayContent(
                SelectedDay(besideDate, beside),
                timeFormat,
                actions.timeline,
                minHeight,
                Modifier.matchParentSize().graphicsLayer {
                    val offset = swipe.translation()
                    translationX = offset - sign(offset) * size.width
                },
            )
        }
    }
}

/**
 * TalkBack's way to the neighbouring days, like Home's: the block is labelled with its date (a region with actions
 * but no label is never a focus stop), with "Previous day" and, unless it is today, "Next day".
 */
@Composable
private fun Modifier.dayActions(
    day: SelectedDay?,
    today: LocalDate,
    onShowDay: (LocalDate) -> Unit,
): Modifier {
    val previous = stringResource(R.string.home_previous_day)
    val next = stringResource(R.string.home_next_day)
    val locale = LocalConfiguration.current.locales[0]
    val label =
        stringResource(
            R.string.home_day_timeline,
            remember(day?.date, locale) {
                day
                    ?.date
                    ?.let {
                        DateTimeFormatter
                            .ofLocalizedDate(
                                FormatStyle.FULL,
                            ).withLocale(locale)
                            .format(it)
                    }.orEmpty()
            },
        )
    if (day == null) return this
    return semantics {
        contentDescription = label
        customActions =
            listOfNotNull(
                CustomAccessibilityAction(previous) {
                    onShowDay(day.date.minusDays(1))
                    true
                },
                if (day.date.isBefore(today)) {
                    CustomAccessibilityAction(next) {
                        onShowDay(day.date.plusDays(1))
                        true
                    }
                } else {
                    null
                },
            )
    }
}

/** How many days apart two dates are, whichever is first; 0 when either is missing (no day to slide from or to). */
private fun daysBetween(
    from: LocalDate?,
    to: LocalDate?,
): Long = if (from == null || to == null) 0L else abs(ChronoUnit.DAYS.between(from, to))

@Composable
private fun SelectedDayContent(
    day: SelectedDay?,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    if (day == null) {
        Spacer(modifier.fillMaxWidth().height(minHeight))
    } else {
        SelectedDayColumn(day, timeFormat, actions, modifier.heightIn(min = minHeight))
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
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    MonthGridLayout(body.weeks, CalendarDay::date, modifier.testTag("calendarGrid")) { day, cellModifier ->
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
            count = day.entryCount,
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
