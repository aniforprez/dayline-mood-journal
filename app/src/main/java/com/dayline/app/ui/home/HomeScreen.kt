package com.dayline.app.ui.home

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.DeletionSnackbars
import com.dayline.app.ui.day.Timeline
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.mood.MoodLevel
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.navigation.BottomBarMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val MinTouchTarget = 48.dp
private val ScreenPadding = 16.dp

/** Space above the timeline or the empty state; the emoji buttons add about 7dp of their own above it. */
private val FeedGap = 8.dp

/** Home tab: wires [HomeViewModel] to [HomeContent]. */
@Composable
fun HomeRoute(
    onOpenDay: (LocalDate) -> Unit,
    onOpenEntry: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = rememberHomeViewModelFactory()),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingDeletions by viewModel.pendingDeletions.collectAsStateWithLifecycle()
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
        onCheckIn = { viewModel.checkIn(it) },
        onUndo = { viewModel.undoCheckIn(it) },
        actions = actions,
        onUndoDelete = { viewModel.undoDelete(it) },
        onDismissDelete = { viewModel.dismissDelete(it) },
        modifier = modifier,
    )
}

@Composable
private fun rememberHomeViewModelFactory(): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services) { HomeViewModel.factory(services.repository, services.clock) }
}

/**
 * Stateless Home content. [confirmations] drives the "Checked in" snackbar; [onUndo] gets its check-in id.
 * [pendingDeletions] drives the "deleted" snackbars, one at a time; [onUndoDelete] gets the deleted item and
 * [onDismissDelete] the one whose snackbar ended without Undo.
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
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    ConfirmationSnackbars(confirmations, snackbarHostState, timeFormat, onUndo)
    DeletionSnackbars(pendingDeletions, snackbarHostState, onUndoDelete, onDismissDelete)

    Box(modifier.fillMaxSize()) {
        // No horizontal content padding: the week strip uses the full screen width and every other item
        // pads itself. The bottom padding clears the + button, which rises above the bar into the content.
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("homeList"),
            contentPadding =
                PaddingValues(
                    top = ScreenPadding,
                    bottom = ScreenPadding + BottomBarMetrics.BUTTON_PROTRUSION,
                ),
        ) {
            // Gaps are set per item, not by the list, because the touch targets (emoji buttons) carry their own
            // padding.
            item {
                Header(state.todayDate, Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = 20.dp))
            }
            item { WeekStrip(state.week, onDayClick) }
            item { MoodRow(onCheckIn, Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = FeedGap)) }
            if (state.todayItems.isEmpty()) {
                item { EmptyState(Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = FeedGap)) }
            } else {
                item {
                    Timeline(
                        items = state.todayItems,
                        timeFormat = timeFormat,
                        actions = actions,
                        modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = FeedGap),
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = BottomBarMetrics.BUTTON_PROTRUSION + 8.dp),
        )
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
            val emoji = MoodLevels.of(confirmation.level)?.emoji.orEmpty()
            val time = timeFormat.format(confirmation.time)
            val stays = confirmation.explicitDayMood?.let { MoodLevels.of(it)?.emoji }
            val message =
                if (stays == null) {
                    resources.getString(R.string.home_checked_in, emoji, time)
                } else {
                    resources.getString(R.string.home_checked_in_stays, emoji, time, stays)
                }
            val result =
                snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) currentOnUndo(confirmation.checkinId)
        }
    }
}

@Composable
private fun Header(
    date: LocalDate,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateText =
        remember(date, locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(date)
        }
    Column(modifier) {
        Text(
            text = stringResource(R.string.home_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = dateText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoodRow(
    onCheckIn: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.home_feeling_now),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Never shows a selection: a tap adds a check-in and the snackbar confirms it.
        Row(Modifier.fillMaxWidth()) {
            MoodLevels.all.forEach { mood ->
                MoodButton(mood, onClick = { onCheckIn(mood.level) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MoodButton(
    mood: MoodLevel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.home_check_in_as, stringResource(mood.nameRes))
    Box(
        modifier =
            modifier
                .heightIn(min = MinTouchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = mood.emoji,
            fontSize = 26.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().testTag("emptyState").padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
