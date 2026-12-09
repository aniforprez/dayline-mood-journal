package com.dayline.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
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
import com.dayline.app.ui.common.restsOn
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Keeps a snackbar above the + button, which rises above the bar into the content. */
private val SnackbarGap = BottomBarMetrics.BUTTON_PROTRUSION + Spacing.Sm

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
 * entry count, then the period's body. Week and Year are one scrolling list; the Month's top part (header, stats,
 * grid) slides away as its selected day scrolls, so a large font or landscape never clips anything.
 * [firstDay] is the first weekday of the year view.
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
                main = { CalendarList(state, actions, timeFormat, firstDay, wide = true) },
            )
        } else {
            CalendarList(state, actions, timeFormat, firstDay, wide = false)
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
 * The period's body. Week and Year are one scrolling list (in the [wide] layout the header and the stats are in the
 * side pane, and the list holds only the body); the Month is a [MonthBody].
 */
@Composable
private fun CalendarList(
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    firstDay: DayOfWeek,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    when (val body = state.body) {
        is CalendarBody.Month -> MonthBody(body, state, actions, timeFormat, wide, modifier)
        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize().testTag("calendarList"),
                // The bottom padding clears the + button and the bar, which the content draws under.
                contentPadding = PaddingValues(bottom = tabBottomPadding(Spacing.Md)),
                verticalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                if (!wide) {
                    item { CalendarHeader(state, actions) }
                    item { CalendarStats(state) }
                }
                when (body) {
                    is CalendarBody.Week -> weekItems(body, state.today, actions)
                    is CalendarBody.Year -> item { YearBody(body, state, firstDay, actions) }
                    is CalendarBody.Month -> Unit
                }
            }
    }
}

/**
 * The Month: the grid (and in the one-pane layout, the header and the stats above it) over the selected day's pager.
 * Each day scrolls on its own; a day swiped to starts at its top. In the one-pane layout the top part slides away as
 * the day scrolls up (or it is dragged up) and comes back once the day is at its top again ([TopCollapse]), staying
 * as it was across a swipe to another day. In the two-pane layout the grid stays.
 */
@Composable
private fun MonthBody(
    body: CalendarBody.Month,
    state: CalendarUi,
    actions: CalendarActions,
    timeFormat: TimeOfDayFormatter,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val collapse = remember { TopCollapse() }
    // Its debounced settle (after a scroll with no fling) is cancelled with the screen, with this scope.
    collapse.scope = rememberCoroutineScope()
    val minDay = with(LocalDensity.current) { MinDayHeight.roundToPx() }
    // Only the one-pane layout collapses; in the two-pane layout the grid stays and the day pager fills the rest.
    val collapsible = if (wide) Modifier else Modifier.nestedScroll(collapse.connection)
    val topPart: @Composable (Modifier) -> Unit = { topModifier ->
        Column(
            topModifier.padding(bottom = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            if (!wide) {
                CalendarHeader(state, actions)
                CalendarStats(state)
            }
            CalendarGrid(body, state, actions)
        }
    }
    val dayArea: @Composable (Modifier) -> Unit = { dayModifier ->
        if (state.loaded) {
            val day = body.selected?.let { SelectedDay(it, body.items, body.neighbours) }
            SelectedDayBlock(day, state.today, timeFormat, actions, dayModifier)
        }
    }
    if (wide) {
        Column(modifier.fillMaxSize()) {
            topPart(Modifier)
            dayArea(Modifier.weight(1f))
        }
    } else {
        CollapsingTopLayout(
            collapse,
            minDay,
            modifier = modifier.fillMaxSize().then(collapsible).trackPointers(collapse),
            top = {
                // A vertical drag on the top part itself collapses or expands it too, and it settles like a top bar.
                topPart(
                    Modifier.draggable(
                        rememberDraggableState { collapse.dragBy(it) },
                        Orientation.Vertical,
                        onDragStopped = { collapse.settle(it) },
                    ),
                )
            },
            day = { dayArea(Modifier.fillMaxSize()) },
        )
    }
}

/** The Month's selected day and its timeline, which change together. */
private data class SelectedDay(
    val date: LocalDate,
    val items: List<DayItem>,
    /** The days beside it, which the pager shows beside the dragged day. */
    val neighbours: Map<LocalDate, List<DayItem>> = emptyMap(),
)

/**
 * Slides the top part away as the day under it scrolls up, then back as the day scrolls down to its top, like a top
 * bar's exit-until-collapsed scrolling: the day scrolls only when the top part is away (up) or the day is not at its
 * top (down).
 */
@Stable
internal class TopCollapse {
    /** The top part's full height, set when it is laid out. */
    var height = 0

    /** How far it has slid up, from 0 to [height]. */
    var offset by mutableFloatStateOf(0f)

    /** The most of the top part that may show, so the day keeps its room; set when it is laid out. */
    var maxShown = Int.MAX_VALUE

    /** How many pixels of the top part have slid up. */
    fun slid(): Int = offset.coerceIn(0f, height.toFloat()).roundToInt()

    /** How many pixels of the top part show (its lower end is where the day starts). */
    fun shown(): Int = (height - slid()).coerceAtMost(maxShown)

    /** Bumped by every drag and every settle, so a running settle can tell that something else has taken over. */
    private var owner = 0

    /** Moves the top part by a finger's [dy] (up is negative); returns how much of it was used. */
    fun dragBy(dy: Float): Float {
        owner++
        val next = (offset - dy).coerceIn(0f, height.toFloat())
        if (next != offset) moving = true
        return (offset - next).also { offset = next }
    }

    /**
     * True from the first frame a drag (or a nested scroll) moves the top part until its settle has ended. The day is
     * measured at the full height meanwhile, so a frame only re-places it; at rest it is measured at what is visible.
     */
    var moving by mutableStateOf(false)
        private set

    /** Thrown inside a settle's animation to stop it once a finger or a newer settle has taken over. */
    private class TakenOver : RuntimeException()

    /**
     * Lets go at [velocity] (px/s, up is negative): slides to fully shown or fully away, the way a quick flick points
     * or, with none, whichever is nearer (a top bar's settle).
     */
    suspend fun settle(velocity: Float = 0f) {
        val away =
            when {
                velocity < -FLICK_SPEED -> true
                velocity > FLICK_SPEED -> false
                else -> offset > height / 2f
            }
        val target = if (away) height.toFloat() else 0f
        val mine = ++owner
        if (target != offset) moving = true
        try {
            animate(offset, target, animationSpec = Motion.spec(Motion.PAGE_MILLIS)) { value, _ ->
                if (owner != mine) throw TakenOver()
                offset = value
            }
        } catch (_: TakenOver) {
            // A drag (or a newer settle) is moving the part now; the animation must not write over it.
        } finally {
            // Only the mover that is still the latest ends the movement (also when this settle is cancelled).
            if (owner == mine) moving = false
        }
    }

    /** Where a debounced settle runs (set by the screen); without one nothing settles by itself. */
    var scope: CoroutineScope? = null

    private var quietSettle: Job? = null

    /**
     * A nested scroll's step. A mouse wheel, the keyboard or a screen reader's scroll action send steps and no fling,
     * so nothing else would settle the top part: a moment after the last step that moved it, it settles. A fling's
     * or a drag's own settle takes over (it bumps [owner]), as does a newer step.
     */
    private fun scrolledBy(dy: Float): Float {
        val used = dragBy(dy)
        if (used != 0f) settleWhenQuiet()
        return used
    }

    /** Whether a finger is down on the month; set by [trackPointers]. */
    private var pointerDown = false

    /**
     * The settle a moment after the last step, but never under a resting finger: it is skipped while a pointer is
     * down, and started again when the last one lifts if nothing else (the drag's stop or the fling) has moved or
     * settled the part by then.
     */
    private fun settleWhenQuiet() {
        quietSettle?.cancel()
        val seen = owner
        quietSettle =
            scope?.launch {
                delay(QUIET_SETTLE_MILLIS)
                if (!pointerDown && owner == seen) settle()
            }
    }

    /** A change in whether any pointer is down. */
    fun pointersChanged(anyDown: Boolean) {
        if (anyDown == pointerDown) return
        pointerDown = anyDown
        if (!anyDown && moving) settleWhenQuiet()
    }

    val connection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y < 0f) Offset(0f, scrolledBy(available.y)) else Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y > 0f) Offset(0f, scrolledBy(available.y)) else Offset.Zero

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                quietSettle?.cancel()
                settle(available.y)
                return Velocity.Zero
            }
        }
}

/**
 * The one-pane Month: the [top] part at its full height with [TopCollapse.offset] of it slid up and clipped away,
 * and the [day] area under it. It never takes the space the day needs: at most all but [minRest] pixels are shown of
 * the top part, so a short screen or a large font still leaves the day some room (the rest of the top part is
 * reached by sliding it).
 *
 * While the top part [moves][TopCollapse.moving] (a drag, a nested scroll, a settle) the offset is read only when
 * placing and drawing, never when measuring: the day is measured at the full height (as when the top part is all the
 * way away) and moved down by what the top part shows, its lower end below the window. A drag frame then only
 * re-places and re-draws; it does not measure the day's text again. At rest the day is measured at what is visible,
 * so its list scrolls to the last row and a screen reader or the keyboard can reach all of it.
 */
@Composable
internal fun CollapsingTopLayout(
    collapse: TopCollapse,
    minRest: Int,
    top: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    day: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box(
                Modifier.drawWithContent {
                    // Only what the top part shows: its lower part would otherwise draw over the day.
                    val slid = collapse.slid()
                    clipRect(top = slid.toFloat(), bottom = (slid + collapse.shown()).toFloat()) {
                        this@drawWithContent.drawContent()
                    }
                },
            ) { top() }
            day()
        },
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val total = constraints.maxHeight
        val topPlaceable = measurables[0].measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        collapse.height = topPlaceable.height
        collapse.maxShown = (total - minRest).coerceAtLeast(0)
        // Moving: the full height, whatever the offset (not read here), so a frame only re-places the day. At rest:
        // what is visible, so the day's list scrolls to its last row and a screen reader sees all it can reach.
        val dayHeight = if (collapse.moving) total else total - collapse.shown()
        val dayPlaceable = measurables.getOrNull(1)?.measure(Constraints.fixed(constraints.maxWidth, dayHeight))
        layout(constraints.maxWidth, total) {
            topPlaceable.place(0, -collapse.slid())
            dayPlaceable?.place(0, collapse.shown())
        }
    }
}

/** Tells [collapse] whether a finger is down anywhere in this container, watching without consuming anything. */
internal fun Modifier.trackPointers(collapse: TopCollapse): Modifier =
    pointerInput(collapse) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                collapse.pointersChanged(event.changes.any { it.pressed })
            }
        }
    }

/** How long after the last step of a scroll without a fling the top part settles. */
private const val QUIET_SETTLE_MILLIS = 150L

/** A release faster than this (px/s) slides the top part the way it points, whatever its position. */
private const val FLICK_SPEED = 800f

/** The least the day area keeps below the top part, so its heading and a row are in reach. */
private val MinDayHeight = 160.dp

/**
 * The selected day's heading and timeline as one block, which can be swiped to the next or the previous day (a
 * [DayPager]). A change of one day slides; any other change (a far day tapped in the grid, Today, another period,
 * where the day appears or goes) fades like a page ([Motion.PAGE_MILLIS]) with the heading staying where it is: a new
 * pager for the new day replaces the old one, so no day between is passed through. With animations off it changes at
 * once. The block fills the space below the top part; a long day scrolls to its last row and the bottom padding, no
 * further. [day] is null when no day of the shown period is chosen: the block is then empty.
 */
@Composable
private fun SelectedDayBlock(
    day: SelectedDay?,
    today: LocalDate,
    timeFormat: TimeOfDayFormatter,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val jumps = remember { Jumps() }
    val shown = Shown(jumps.epochOf(day?.date), day)
    val content: @Composable (Shown) -> Unit = { s ->
        if (s.day != null) DayPager(s.day, today, timeFormat, actions)
    }
    Box(modifier.testTag("selectedDayBlock").dayActions(day, today, actions.onShowDay)) {
        if (!animationsEnabled()) {
            content(shown)
        } else {
            AnimatedContent(
                targetState = shown,
                transitionSpec = {
                    fadeIn(Motion.spec(Motion.PAGE_MILLIS)) togetherWith
                        fadeOut(Motion.spec(Motion.PAGE_MILLIS)) using
                        SizeTransform(clip = true) { _, _ -> Motion.spec(Motion.PAGE_MILLIS) }
                },
                // A one-day change or a change to the day's rows (a delete, an undo) stays in the same pager.
                contentKey = { it.epoch },
                label = "selectedDay",
            ) { content(it) }
        }
    }
}

/** What the block shows: the [day] (null: none chosen), and which pager ([epoch]) it is in. */
private data class Shown(
    val epoch: Int,
    val day: SelectedDay?,
)

/** Counts the changes that are not to the neighbouring day (and not none): each one is a fade to a new pager. */
private class Jumps {
    private var date: LocalDate? = null
    private var epoch = 0

    fun epochOf(next: LocalDate?): Int {
        if (next != date && daysBetween(date, next) != 1L) epoch++
        date = next
        return epoch
    }
}

/**
 * The days up to today as pages, in date order (mirrored right-to-left; a page is its date's epoch day, so none lies
 * after today): a drag slides the neighbouring day in beside the current one. Like Home's pager, the day the pager
 * settles on is reported through [CalendarActions.onShowDay], and when the chosen [day] changes elsewhere (the
 * grid, TalkBack, Today) the pager slides to it. Only the chosen day and its neighbours have rows; a page of a
 * day whose rows are not known is blank, and is never on screen but beside the chosen day.
 */
@Composable
private fun DayPager(
    day: SelectedDay,
    today: LocalDate,
    timeFormat: TimeOfDayFormatter,
    actions: CalendarActions,
) {
    val selectedPage = day.date.toEpochDay().toInt()
    val pagerState = rememberPagerState(initialPage = selectedPage) { today.toEpochDay().toInt() + 1 }
    val animationsEnabled = rememberAnimationsEnabled()
    // The page the pager itself last reported as the chosen day: the change that comes back needs no scroll, and a
    // second swipe already under way is not pulled back to it.
    val reported = remember { mutableStateOf<Int?>(null) }
    // After a change to the chosen day from elsewhere: at rest on it, nothing; else all the way to it.
    LaunchedEffect(pagerState, selectedPage) {
        val fromPager = reported.value == selectedPage
        reported.value = null
        if (fromPager || pagerState.restsOn(selectedPage)) return@LaunchedEffect
        if (animationsEnabled()) pagerState.animateScrollToPage(selectedPage) else pagerState.scrollToPage(selectedPage)
    }
    val current by rememberUpdatedState(selectedPage)
    val show by rememberUpdatedState(actions.onShowDay)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage.takeIf { pagerState.restsOn(pagerState.currentPage) } }
            .filterNotNull()
            .collect {
                if (it != current) {
                    reported.value = it
                    show(LocalDate.ofEpochDay(it.toLong()))
                }
            }
    }
    // Each page scrolls on its own, so a day swiped to starts at its top, whatever the one it came from showed.
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), key = { it }) { page ->
        val date = LocalDate.ofEpochDay(page.toLong())
        // Reads [day] so the pages are composed again when the rows change; a day it does not hold is blank.
        val rows = if (date == day.date) day.items else day.neighbours[date]
        rows?.let { SelectedDayPage(SelectedDay(date, it), timeFormat, actions.timeline) }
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

/** One day's page: its own list, with room below for the + button and the bar, which the content draws under. */
@Composable
private fun SelectedDayPage(
    day: SelectedDay,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
) {
    LazyColumn(
        Modifier.fillMaxSize().testTag("calendarList"),
        contentPadding = PaddingValues(bottom = tabBottomPadding(Spacing.Md)),
    ) {
        item { SelectedDayColumn(day, timeFormat, actions) }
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
