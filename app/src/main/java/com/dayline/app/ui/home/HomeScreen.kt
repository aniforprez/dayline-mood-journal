package com.dayline.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.calendar.firstDay
import com.dayline.app.ui.common.CenteredRemainder
import com.dayline.app.ui.common.DateHeader
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.TimelinePosition
import com.dayline.app.ui.day.timelineItems
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.Spacing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.Locale

private val ScreenPadding = Spacing.Md

/** The search button is the minimum touch target; the end padding keeps its icon on the screen's 16dp margin. */
private val SearchButtonSize = 48.dp
private val SearchButtonEndPadding = Spacing.Xs

/** Space between the week strip and the timeline. */
private val FeedGap = Spacing.Sm

/** Below this share of the screen's height the header stays put; above it, it scrolls with the list. */
private const val FIXED_HEADER_MAX_SHARE = 0.4f

/** The list's first item is always the header, so the item indexes do not depend on whether it is pinned. */
private const val HEADER_KEY = "header"

/** Home tab: wires [HomeViewModel] to [HomeContent]. */
@Composable
fun HomeRoute(
    onOpenDay: (LocalDate) -> Unit,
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
    val actions =
        remember(viewModel, onOpenEntry) {
            TimelineActions(onOpenEntry = onOpenEntry, onDelete = { viewModel.delete(it) })
        }
    HomeContent(
        state = state,
        confirmations = viewModel.confirmations,
        pendingDeletions = pendingDeletions,
        onDayClick = onOpenDay,
        // The face flies as soon as the check-in is written, before anything else is read.
        onCheckIn = { level -> viewModel.checkIn(level) { id -> flights?.checkInAdded(id, level) } },
        onUndo = { viewModel.undoCheckIn(it) },
        actions = actions,
        onUndoDelete = { viewModel.undoDelete(it) },
        onDismissDelete = { viewModel.dismissDelete(it) },
        onSearch = onOpenSearch,
        modifier = modifier,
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
 */
@Suppress("LongParameterList", "UnstableCollections") // Stateless content; the pending list holds a few items.
@Composable
fun HomeContent(
    state: HomeUi,
    confirmations: Flow<CheckInConfirmation>,
    pendingDeletions: List<DeletedItem>,
    onDayClick: (LocalDate) -> Unit,
    onCheckIn: (Int) -> Unit,
    onUndo: (Long) -> Unit,
    actions: TimelineActions,
    onUndoDelete: (DeletedItem) -> Unit,
    onDismissDelete: (DeletedItem) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    ConfirmationSnackbars(confirmations, snackbarHostState, timeFormat, onUndo)
    DeletionSnackbars(pendingDeletions, snackbarHostState, onUndoDelete, onDismissDelete)
    // Saved with the screen: rotation, and leaving for an editor and coming back, keep the scroll position.
    val listState = rememberLazyListState()
    // The first row of a day: the list opens with no rows (so it looks like the empty home, minus its message) and
    // the row is added a frame later, so it grows in and the prompt slides instead of jumping. The list and the
    // scroll to the now node both read [shown], so they always agree on the rows.
    var afterEmpty by remember { mutableStateOf(false) }
    val shown = if (afterEmpty && state.todayItems.isNotEmpty()) state.copy(todayItems = emptyList()) else state
    ScrollToNowNode(shown, listState)

    BoxWithConstraints(modifier.fillMaxSize()) {
        var headerHeight by remember { mutableIntStateOf(0) }
        val pinHeader = headerHeight <= with(LocalDensity.current) { (maxHeight * FIXED_HEADER_MAX_SHARE).roundToPx() }
        val header: @Composable () -> Unit = {
            HomeHeader(state, onDayClick, onSearch, Modifier.onSizeChanged { headerHeight = it.height })
        }
        Column(Modifier.fillMaxSize()) {
            if (pinHeader) header()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !state.loaded -> Unit
                    state.todayItems.isEmpty() -> {
                        SideEffect { afterEmpty = true }
                        EmptyHome(pinHeader, header, onCheckIn)
                    }
                    else -> {
                        LaunchedEffect(Unit) {
                            withFrameNanos { }
                            afterEmpty = false
                        }
                        TimelineList(shown, listState, pinHeader, header, timeFormat, actions, onCheckIn)
                    }
                }
            }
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

@Composable
private fun TimelineList(
    state: HomeUi,
    listState: LazyListState,
    pinHeader: Boolean,
    header: @Composable () -> Unit,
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
        item(key = HEADER_KEY, contentType = HEADER_KEY) { if (!pinHeader) header() }
        timelineItems(
            items = state.todayItems,
            timeFormat = timeFormat,
            actions = actions,
            modifier = Modifier.padding(horizontal = ScreenPadding),
            now = { position, rowModifier -> NowRow(position, onCheckIn, rowModifier) },
            nowFirst = state.order == TimelineOrder.NEWEST_FIRST,
        )
    }
}

/** Nothing yet: the now node at the top with no line, the message centered in the rest of the space. */
@Composable
private fun EmptyHome(
    pinHeader: Boolean,
    header: @Composable () -> Unit,
    onCheckIn: (Int) -> Unit,
) {
    CenteredRemainder(
        bottomInset = tabBottomPadding(ScreenPadding),
        message = { EmptyState(Modifier.padding(horizontal = ScreenPadding)) },
        modifier = Modifier.testTag("homeList"),
    ) {
        if (!pinHeader) header()
        val alone = TimelinePosition(hasAbove = false, hasBelow = false)
        NowRow(alone, onCheckIn, Modifier.padding(horizontal = ScreenPadding))
    }
}

@Composable
private fun HomeHeader(
    state: HomeUi,
    onDayClick: (LocalDate) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The strip uses the full screen width; the heading pads itself.
    Column(modifier.padding(top = ScreenPadding, bottom = FeedGap)) {
        DateHeader(
            date = state.todayDate,
            modifier = Modifier.padding(start = ScreenPadding, end = SearchButtonEndPadding, bottom = ScreenPadding),
            isToday = true,
        ) {
            IconButton(onClick = onSearch, Modifier.size(SearchButtonSize)) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.home_search))
            }
        }
        WeekStrip(state.week, state.todayDate, onDayClick)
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
    val keys = state.todayItems.map { it.key }
    LaunchedEffect(state.loaded, state.order, keys) {
        if (!state.loaded) return@LaunchedEffect
        val isNew = keys.any { it !in seen }
        val orderChanged = scrolledForOrder != state.order.name
        seen = seen + keys
        scrolledForOrder = state.order.name
        if (orderChanged || isNew) {
            // Header first, then the items, then the now node (last when oldest first).
            val nowIndex = if (state.order == TimelineOrder.OLDEST_FIRST) keys.size + 1 else 0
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

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.testTag("emptyState"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            text = stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.home_empty_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
