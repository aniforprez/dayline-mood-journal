package com.dayline.app.ui.home

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.services
import com.dayline.app.ui.calendar.firstDay
import com.dayline.app.ui.common.CenteredRemainder
import com.dayline.app.ui.common.DateHeader
import com.dayline.app.ui.common.MainPaneMaxWidth
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.PaneSplit
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.common.rememberPaneSplit
import com.dayline.app.ui.common.rememberWindowSpan
import com.dayline.app.ui.common.sidePaneWidth
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.TimelinePosition
import com.dayline.app.ui.day.timelineItems
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.Spacing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

private val ScreenPadding = Spacing.Md

/** The search button is the minimum touch target; the end padding keeps its icon on the screen's 16dp margin. */
private val SearchButtonSize = 48.dp
private val SearchButtonEndPadding = Spacing.Xs

/** Space between the week strip and the timeline. */
private val FeedGap = Spacing.Sm

/** Below this share of the screen's height the header stays put; above it, it scrolls with the list. */
private const val FIXED_HEADER_MAX_SHARE = 0.4f

/**
 * The wide layout's left pane is at least as wide as the week strip needs, grows with a big window to at most this
 * wide, and is never more than this share of the width.
 */
private val SIDE_PANE_MIN_WIDTH = 360.dp
private val SIDE_PANE_MAX_WIDTH = 480.dp
private const val SIDE_PANE_MAX_SHARE = 0.5f

/** The list's first item is always the header, so the item indexes do not depend on whether it is pinned. */
private const val HEADER_KEY = "header"

/**
 * Home tab: wires [HomeViewModel] to [HomeContent]. [onSelectedChange] reports the selected day when it is a past
 * one, and null on today, so the + button in the bar can open the editor for it while this tab is shown.
 */
@Composable
fun HomeRoute(
    onSelectedChange: (LocalDate?) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = rememberHomeViewModelFactory()),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingDeletions by viewModel.pendingDeletions.collectAsStateWithLifecycle()
    val flights = LocalFaceFlights.current
    // The system time zone may have changed while the app was in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshToday() }
    val currentOnSelectedChange by rememberUpdatedState(onSelectedChange)
    val pastDay = state.selectedDate.takeIf { !state.showsNowPrompt }
    LaunchedEffect(pastDay) { currentOnSelectedChange(pastDay) }
    val actions =
        remember(viewModel, onOpenEntry) {
            TimelineActions(onOpenEntry = onOpenEntry, onDelete = { viewModel.delete(it) })
        }
    HomeContent(
        state = state,
        confirmations = viewModel.confirmations,
        pendingDeletions = pendingDeletions,
        onSelectDay = { viewModel.selectDay(it) },
        // The face flies as soon as the check-in is written, before anything else is read.
        onCheckIn = { level -> viewModel.checkIn(level) { id -> flights?.checkInAdded(id, level) } },
        onUndo = { viewModel.undoCheckIn(it) },
        actions = actions,
        onUndoDelete = { viewModel.undoDelete(it) },
        onDismissDelete = { viewModel.dismissDelete(it) },
        onSearch = onOpenSearch,
        modifier = modifier,
        onSetDayMood = { date, level -> viewModel.setDayMood(date, level) },
        onClearDayMood = { viewModel.clearDayMood(it) },
    )
}

@Composable
private fun rememberHomeViewModelFactory(): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services) {
        HomeViewModel.factory(
            services.repository,
            services.clock,
            services.settingsStore.timelineOrder(),
            services.settingsStore.weekStart().map { it.firstDay(Locale.getDefault()) },
        )
    }
}

/**
 * Stateless Home content. [confirmations] drives the "Checked in" snackbar; [onUndo] gets its check-in id.
 * [pendingDeletions] drives the "deleted" snackbar, always for the newest; [onUndoDelete] gets the deleted item and
 * [onDismissDelete] the one whose snackbar ended without Undo.
 *
 * The header and week strip stay fixed while the timeline scrolls, unless they would take too much of the
 * screen (a short screen, landscape, a large font): then they are the first item of the list. Oldest first, the
 * list opens at the bottom, on the now node; newest first, at the top.
 *
 * Home pages through the strip's week up to today and shows the [HomeUi.selectedDate]. A drag slides the
 * neighbouring day in beside it (towards the end side goes back a day) and reports the day the pager settles on; a
 * tap on a strip day or the "Previous day" / "Next day" accessibility actions call [onSelectDay], only ever with a
 * day that can be selected, and the pager slides to the new selection. Only today's page asks "How are you feeling
 * now?".
 */
@Suppress("LongParameterList", "UnstableCollections") // Stateless content; the pending list holds a few items.
@Composable
fun HomeContent(
    state: HomeUi,
    confirmations: Flow<CheckInConfirmation>,
    pendingDeletions: List<DeletedItem>,
    onSelectDay: (LocalDate) -> Unit,
    onCheckIn: (Int) -> Unit,
    onUndo: (Long) -> Unit,
    actions: TimelineActions,
    onUndoDelete: (DeletedItem) -> Unit,
    onDismissDelete: (DeletedItem) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    onSetDayMood: (LocalDate, Int) -> Unit = { _, _ -> },
    onClearDayMood: (LocalDate) -> Unit = {},
    onFutureDayLongPress: (() -> Unit)? = null,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    val onDayLongClick = rememberDayMoodDrawer(state.week, onSetDayMood, onClearDayMood, onFutureDayLongPress)
    ConfirmationSnackbars(confirmations, snackbarHostState, timeFormat, onUndo)
    DeletionSnackbars(pendingDeletions, snackbarHostState, onUndoDelete, onDismissDelete)

    val span = rememberWindowSpan()
    BoxWithConstraints(modifier.fillMaxSize().then(span.modifier)) {
        var headerHeight by remember { mutableIntStateOf(0) }
        // In the wide layout the header has a pane of its own, so it is never part of the list. Over a fold (a book
        // posture) the panes meet at the hinge.
        val preferred = sidePaneWidth(maxWidth, SIDE_PANE_MIN_WIDTH, SIDE_PANE_MAX_WIDTH, SIDE_PANE_MAX_SHARE)
        val paneSplit = rememberPaneSplit(span, preferred)
        val split = if (LocalAppLayout.current.wide) paneSplit else null
        val pinHeader =
            split != null ||
                headerHeight <= with(LocalDensity.current) { (maxHeight * FIXED_HEADER_MAX_SHARE).roundToPx() }
        // Given the day it is drawn for: in the list, each day's page has its own header.
        val header: @Composable (HomeUi) -> Unit = { day ->
            HomeHeader(day, onSelectDay, onDayLongClick, onSearch, Modifier.onSizeChanged { headerHeight = it.height })
        }
        if (state.loaded) {
            DayPager(state, onSelectDay, pinHeader, header, Modifier.fillMaxSize(), split) { day ->
                HomeDay(day, pinHeader, header, timeFormat, actions, onCheckIn)
            }
        } else if (split != null) {
            SidePane(split.side) { header(state) }
        } else if (pinHeader) {
            header(state)
        }
        // Floats over the list, so a bar never changes the list's size or scroll; the gap starts at the bar's top.
        SnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).padding(bottom = snackbarGap + LocalBottomBarPadding.current),
        )
    }
}

/** Keeps the bottom snackbar above the + button, which rises above the bar into the content. */
private val snackbarGap get() = BottomBarMetrics.BUTTON_PROTRUSION + Spacing.Sm

/**
 * One day's timeline, or its empty state. Each day has its own list state, so a day always opens at its now node (or
 * its end) and rotating keeps the scroll position.
 */
@Composable
private fun HomeDay(
    state: HomeUi,
    pinHeader: Boolean,
    header: @Composable (HomeUi) -> Unit,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    onCheckIn: (Int) -> Unit,
) {
    // Saved with the screen: rotation, and leaving for an editor and coming back, keep the scroll position.
    val listState = rememberLazyListState()
    // The first row of a day: the list opens with no rows (so it looks like the empty home, minus its message) and
    // the row is added a frame later, so it grows in and the prompt slides instead of jumping. The list and the
    // scroll to the now node both read [shown], so they always agree on the rows.
    var afterEmpty by remember { mutableStateOf(false) }
    val shown = if (afterEmpty && state.items.isNotEmpty()) state.copy(items = emptyList()) else state
    ScrollToNowNode(shown, listState)
    if (state.items.isEmpty()) {
        SideEffect { afterEmpty = true }
        EmptyHome(state, pinHeader, header, onCheckIn)
    } else {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            afterEmpty = false
        }
        TimelineList(shown, listState, pinHeader, header, timeFormat, actions, onCheckIn)
    }
}

@Composable
private fun TimelineList(
    state: HomeUi,
    listState: LazyListState,
    pinHeader: Boolean,
    header: @Composable (HomeUi) -> Unit,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    onCheckIn: (Int) -> Unit,
) {
    // Oldest first, a list that gets shorter must not push the now node out of view.
    KeepAtEnd(listState, enabled = state.order == TimelineOrder.OLDEST_FIRST)
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("homeList"),
        state = listState,
        // The bottom padding clears the + button and the bar, which the content draws under.
        contentPadding = PaddingValues(bottom = tabBottomPadding(ScreenPadding)),
    ) {
        item(key = HEADER_KEY, contentType = HEADER_KEY) { if (!pinHeader) header(state) }
        timelineItems(
            items = state.items,
            timeFormat = timeFormat,
            actions = actions,
            modifier = Modifier.padding(horizontal = ScreenPadding),
            now =
                if (state.showsNowPrompt) {
                    { position, rowModifier -> NowRow(position, onCheckIn, rowModifier) }
                } else {
                    null
                },
            nowFirst = state.order == TimelineOrder.NEWEST_FIRST,
        )
    }
}

/**
 * Nothing yet: today, the now node at the top with no line; a past day has no now node. The message is centered in
 * the rest of the space.
 */
@Composable
private fun EmptyHome(
    state: HomeUi,
    pinHeader: Boolean,
    header: @Composable (HomeUi) -> Unit,
    onCheckIn: (Int) -> Unit,
) {
    CenteredRemainder(
        bottomInset = tabBottomPadding(ScreenPadding),
        message = { EmptyState(isToday = state.showsNowPrompt, Modifier.padding(horizontal = ScreenPadding)) },
        modifier = Modifier.testTag("homeList"),
    ) {
        if (!pinHeader) header(state)
        if (state.showsNowPrompt) {
            val alone = TimelinePosition(hasAbove = false, hasBelow = false)
            NowRow(alone, onCheckIn, Modifier.padding(horizontal = ScreenPadding))
        }
    }
}

/**
 * The selected day's date beside the search button, and the week strip. The date cross-fades when it changes
 * ([Motion.PAGE_MILLIS]); with animations off it changes at once.
 */
@Composable
private fun HomeHeader(
    state: HomeUi,
    onSelectDay: (LocalDate) -> Unit,
    onDayLongClick: (LocalDate) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The strip uses the full screen width; the heading pads itself.
    Column(modifier.padding(top = ScreenPadding, bottom = FeedGap)) {
        Row(
            modifier = Modifier.padding(start = ScreenPadding, end = SearchButtonEndPadding, bottom = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val animationsEnabled = rememberAnimationsEnabled()
            if (animationsEnabled()) {
                Crossfade(
                    targetState = state.selectedDate,
                    modifier = Modifier.weight(1f),
                    animationSpec = Motion.spec(Motion.PAGE_MILLIS),
                    label = "homeDate",
                ) { date -> DateHeader(date = date, isToday = date == state.todayDate) }
            } else {
                DateHeader(date = state.selectedDate, isToday = state.showsNowPrompt, modifier = Modifier.weight(1f))
            }
            IconButton(onClick = onSearch, Modifier.size(SearchButtonSize)) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.home_search))
            }
        }
        WeekStrip(state.week, state.todayDate, state.selectedDate, onSelectDay, onDayLongClick = onDayLongClick)
    }
}

/**
 * Shows the day-mood drawer for the day last long-pressed in the strip (kept across rotation), and returns the strip's
 * long-press handler: a day up to today opens the drawer; a future day says so with [onFutureDayLongPress] (a toast
 * when null) and nothing else. The drawer reads the day from [week], so it follows the database while it is open.
 */
@Suppress("UnstableCollections")
@Composable
private fun rememberDayMoodDrawer(
    week: List<DayOverview>,
    onSetDayMood: (LocalDate, Int) -> Unit,
    onClearDayMood: (LocalDate) -> Unit,
    onFutureDayLongPress: (() -> Unit)?,
): (LocalDate) -> Unit {
    var openDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val futureMessage = stringResource(R.string.strip_future_day_mood)
    val futureHandler = onFutureDayLongPress ?: { Toast.makeText(context, futureMessage, Toast.LENGTH_SHORT).show() }
    val day = week.firstOrNull { it.date.toEpochDay() == openDay && !it.isFuture }
    if (day != null) {
        DayMoodDrawer(
            day = day,
            onMood = {
                onSetDayMood(day.date, it)
                openDay = null
            },
            onUseCheckins = {
                onClearDayMood(day.date)
                openDay = null
            },
            onDismiss = { openDay = null },
        )
    }
    return { date ->
        if (week.firstOrNull { it.date == date }?.isFuture == false) openDay = date.toEpochDay() else futureHandler()
    }
}

/**
 * Takes the list to the now node when Home opens (the bottom oldest first, the top newest first), when the order
 * setting changes, and whenever an item appears that the screen has not seen yet: a check-in or a new entry,
 * made here or elsewhere. A deleted item that comes back with Undo was seen before, so it does not count. What
 * has been seen is saved with the screen, so rotating or coming back from an editor keeps the scroll position.
 */
@Composable
private fun ScrollToNowNode(
    state: HomeUi,
    listState: LazyListState,
) {
    var scrolledForOrder by rememberSaveable { mutableStateOf<String?>(null) }
    var seen by rememberSaveable(stateSaver = SeenKeysSaver) { mutableStateOf(emptySet<String>()) }
    val keys = state.items.map { it.key }
    LaunchedEffect(state.loaded, state.order, keys) {
        if (!state.loaded) return@LaunchedEffect
        val isNew = keys.any { it !in seen }
        val orderChanged = scrolledForOrder != state.order.name
        seen = seen + keys
        scrolledForOrder = state.order.name
        if (orderChanged || isNew) {
            // Header first, then the items, then the now node (last when oldest first). A past day has no now node:
            // oldest first, it opens on its last item.
            val nowIndex =
                when {
                    state.order == TimelineOrder.NEWEST_FIRST -> 0
                    state.showsNowPrompt -> keys.size + 1
                    else -> keys.size
                }
            // A new item that leaves the whole now node in view needs no scroll; scrolling anyway would cut short
            // the slide of the rows into their new places. The check waits for the frame that lays the new item out.
            if (!orderChanged) withFrameNanos { }
            val layout = listState.layoutInfo
            val now = layout.visibleItemsInfo.firstOrNull { it.index == nowIndex }
            val nowInView =
                now != null && now.offset + now.size <= layout.viewportEndOffset - layout.afterContentPadding
            if (orderChanged || !nowInView) listState.scrollToItem(nowIndex)
        }
    }
}

private val SeenKeysSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * When the list's height changes while it shows its end, it keeps showing its end. It ignores the state before
 * the list's first layout, so a restored scroll position is not taken for "at the end".
 */
@Composable
internal fun KeepAtEnd(
    listState: LazyListState,
    enabled: Boolean,
) {
    LaunchedEffect(listState, enabled) {
        if (!enabled) return@LaunchedEffect
        var wasAtEnd = false
        var height = -1
        snapshotFlow { listState.layoutInfo.viewportSize.height to !listState.canScrollForward }
            .collect { (viewportHeight, atEnd) ->
                // Before the first layout the state says "no size, nothing to scroll": that is not a real end.
                if (viewportHeight == 0 || listState.layoutInfo.totalItemsCount == 0) return@collect
                if (height >= 0 && viewportHeight != height && wasAtEnd) {
                    // Only when the end would otherwise be cut off: scrolling a list that still fits would cut
                    // short the rows sliding into place beside whatever shortened it.
                    if (listState.canScrollForward) listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
                } else {
                    wasAtEnd = atEnd
                }
                height = viewportHeight
            }
    }
}

@Composable
private fun ConfirmationSnackbars(
    confirmations: Flow<CheckInConfirmation>,
    snackbarHostState: SnackbarHostState,
    timeFormat: TimeOfDayFormatter,
    onUndo: (Long) -> Unit,
) {
    val resources = LocalResources.current
    val undoLabel = stringResource(R.string.undo)
    val currentOnUndo by rememberUpdatedState(onUndo)
    LaunchedEffect(confirmations, timeFormat) {
        // A newer check-in replaces the older snackbar; each Undo only ever deletes its own check-in.
        confirmations.collectLatest { confirmation ->
            val mood = MoodLevels.of(confirmation.level)?.let { resources.getString(it.nameRes) }.orEmpty()
            val time = timeFormat.format(confirmation.time)
            val stays = confirmation.explicitDayMood?.let { MoodLevels.of(it) }?.let { resources.getString(it.nameRes) }
            val message =
                if (stays == null) {
                    resources.getString(R.string.home_checked_in, mood, time)
                } else {
                    resources.getString(R.string.home_checked_in_stays, mood, time, stays)
                }
            val result =
                snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) currentOnUndo(confirmation.checkinId)
        }
    }
}

/** Today: "Nothing yet today" and how to start. A past day: the Calendar's "Nothing on this day". */
@Composable
private fun EmptyState(
    isToday: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.testTag("emptyState"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            text = stringResource(if (isToday) R.string.home_empty_title else R.string.day_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (isToday) {
            Text(
                text = stringResource(R.string.home_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The week's days up to today as pages, in date order (mirrored right-to-left): a drag slides the neighbouring day in
 * beside the current one, with its content, and the pager snaps to a day when let go; there is no page before the
 * first day of the week or after today. [HomeUi.selectedDate] stays the one selection: the day the pager settles on
 * is reported through [onSelectDay], and when the selection changes elsewhere (the strip, an accessibility action,
 * midnight, restored state) the pager slides to it, or jumps with animations off. The pinned [header] shows the day
 * the pager is heading for: never changed mid-drag, it switches as the finger lifts or a slide starts. Each page is
 * [page] for its day, with its own scroll state.
 */
@Suppress("ContentSlotReused") // The pager slot is composed in one of the two layouts at a time, never both.
@Composable
private fun DayPager(
    state: HomeUi,
    onSelectDay: (LocalDate) -> Unit,
    pinHeader: Boolean,
    header: @Composable (HomeUi) -> Unit,
    modifier: Modifier = Modifier,
    split: PaneSplit? = null,
    page: @Composable (HomeUi) -> Unit,
) {
    val days = state.selectableDays
    val selectedPage = days.indexOf(state.selectedDate).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = selectedPage) { days.size }
    val animationsEnabled = rememberAnimationsEnabled()
    LaunchedEffect(pagerState, selectedPage) {
        // Already at rest on it: the pager itself settled there. Anywhere else, even part way to it (a slide that
        // this change cut short stops where it is), it goes all the way.
        if (pagerState.restsOn(selectedPage)) return@LaunchedEffect
        if (animationsEnabled()) pagerState.animateScrollToPage(selectedPage) else pagerState.scrollToPage(selectedPage)
    }
    val current by rememberUpdatedState(state)
    val select by rememberUpdatedState(onSelectDay)
    LaunchedEffect(pagerState) {
        // Only at rest on a whole page: a drag and the fling after it are two scrolls, and the page between them is
        // not settled yet; a slide cut short by a new selection stops part way, and the next slide takes it on. A
        // move towards the selection ends on the selected day, so it reports nothing.
        snapshotFlow { pagerState.settledPage.takeIf { pagerState.restsOn(pagerState.currentPage) } }
            .filterNotNull()
            .collect { settled ->
                val day = current.selectableDays.getOrNull(settled)
                if (day != null && day != current.selectedDate) select(day)
            }
    }
    // The day the header and strip show: never changed mid-drag; once the finger lifts, the day the pager heads for
    // (a fling's target, a strip tap's or a retargeted slide's), well before the snap ends.
    var shownDay by remember { mutableStateOf(state.selectedDate) }
    val dragged = pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage.takeUnless { dragged.value } }
            .filterNotNull()
            .collect { target -> current.selectableDays.getOrNull(target)?.let { shownDay = it } }
    }
    val pager: @Composable () -> Unit = {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { days[it].toEpochDay() },
        ) { index ->
            page(state.forDay(days[index]))
        }
    }
    if (split != null) {
        // The header and strip on the left, the days on the right at the full height (stopping at a reading width).
        Row(modifier) {
            SidePane(split.side) { header(state.forDay(shownDay)) }
            Spacer(Modifier.width(split.gap))
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                DayRegion(state, onSelectDay, Modifier.widthIn(max = MainPaneMaxWidth).fillMaxSize(), pager)
            }
        }
    } else {
        Column(modifier) {
            if (pinHeader) header(state.forDay(shownDay))
            DayRegion(state, onSelectDay, Modifier.weight(1f).fillMaxWidth(), pager)
        }
    }
}

/** The wide layout's left pane: fixed, never scrolled away with the days; it scrolls only if it cannot fit. */
@Composable
private fun SidePane(
    width: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .testTag("homeSidePane"),
    ) {
        content()
    }
}

/** Not scrolling, and showing exactly [page], not part of a neighbour. */
private fun PagerState.restsOn(page: Int): Boolean =
    !isScrollInProgress && currentPage == page && abs(currentPageOffsetFraction) < PAGE_AT_REST_FRACTION

/** A page offset this small is a whole page: the snap ends on the page, give or take rounding. */
private const val PAGE_AT_REST_FRACTION = 0.001f

/**
 * The day's area, labelled with the selected day so TalkBack can stop on it and reach its "Previous day" and "Next
 * day" actions, which call [onSelectDay]; the strip's days are TalkBack's other way.
 */
@Composable
private fun DayRegion(
    state: HomeUi,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val previousLabel = stringResource(R.string.home_previous_day)
    val nextLabel = stringResource(R.string.home_next_day)
    // A region with actions but no label is never a TalkBack focus stop, so its actions could not be reached. The
    // label is not a merge: each card inside stays a focus stop of its own.
    val locale = LocalConfiguration.current.locales[0]
    val dayLabel =
        stringResource(
            R.string.home_day_timeline,
            remember(state.selectedDate, locale) {
                DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(state.selectedDate)
            },
        )
    Box(
        modifier.testTag("homeDay").semantics {
            contentDescription = dayLabel
            customActions =
                listOfNotNull(
                    state.previousDay?.let { day ->
                        CustomAccessibilityAction(previousLabel) {
                            onSelectDay(day)
                            true
                        }
                    },
                    state.nextDay?.let { day ->
                        CustomAccessibilityAction(nextLabel) {
                            onSelectDay(day)
                            true
                        }
                    },
                )
        },
    ) {
        content()
    }
}
