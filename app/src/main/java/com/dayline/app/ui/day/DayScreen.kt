package com.dayline.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.common.CenteredRemainder
import com.dayline.app.ui.common.DateHeader
import com.dayline.app.ui.common.ReadingColumn
import com.dayline.app.ui.common.TimePickerDialog
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.mood.MoodChoiceRow
import com.dayline.app.ui.mood.MoodFace
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette
import com.dayline.app.ui.theme.mutedOnMoodTint
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val MinTouchTarget = 48.dp
private val MoodBandCorner = 16.dp

/** The size the 36sp emoji had: its visible glyph was about 1.15 times its font size. */
private val MoodBandFaceSize = 40.dp

/** Space kept clear at the bottom of the list for the + button. */
private val FabClearance = 96.dp
private const val MINUTES_PER_HOUR = 60

/** What the Day screen can do. */
class DayActions(
    val onBack: () -> Unit = {},
    val onNewEntry: () -> Unit = {},
    val onSetDayMood: (Int) -> Unit = {},
    val onClearDayMood: () -> Unit = {},
    /** The level and the time the user picked, or null for now. */
    val onAddCheckin: (Int, LocalTime?) -> Unit = { _, _ -> },
    val onUndoDelete: (DeletedItem) -> Unit = {},
    val onDismissDelete: (DeletedItem) -> Unit = {},
    val timeline: TimelineActions = TimelineActions(),
)

/** One day: its mood, a way to add a check-in, and its timeline. Wires [DayViewModel] to [DayContent]. */
@Composable
fun DayRoute(
    date: LocalDate,
    onBack: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onNewEntry: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DayViewModel = viewModel(key = "day-$date", factory = rememberDayViewModelFactory(date)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingDeletions by viewModel.pendingDeletions.collectAsStateWithLifecycle()
    val clock = LocalContext.current.services.clock
    val actions =
        remember(viewModel, onBack, onOpenEntry, onNewEntry) {
            DayActions(
                onBack = onBack,
                onNewEntry = { onNewEntry(viewModel.date) },
                onSetDayMood = { viewModel.setDayMood(it) },
                onClearDayMood = { viewModel.clearDayMood() },
                onAddCheckin = { level, time -> viewModel.addCheckin(level, time) },
                onUndoDelete = { viewModel.undoDelete(it) },
                onDismissDelete = { viewModel.dismissDelete(it) },
                timeline = TimelineActions(onOpenEntry = onOpenEntry, onDelete = { viewModel.delete(it) }),
            )
        }
    DayContent(state, pendingDeletions, viewModel.refusals, actions, clock, modifier)
}

@Composable
private fun rememberDayViewModelFactory(date: LocalDate): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services, date) {
        DayViewModel.factory(services.repository, date, services.clock, services.settingsStore.timelineOrder())
    }
}

@Suppress("UnstableCollections") // The pending list holds a few items.
@Composable
fun DayContent(
    state: DayUi,
    pendingDeletions: List<DeletedItem>,
    refusals: Flow<Unit>,
    actions: DayActions,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val timeFormat = rememberTimeFormatter()
    DeletionSnackbars(pendingDeletions, snackbarHostState, actions.onUndoDelete, actions.onDismissDelete)
    val refusedText = stringResource(R.string.day_checkin_refused)
    LaunchedEffect(refusals) { refusals.collect { snackbarHostState.showSnackbar(refusedText) } }
    var showMoodPicker by rememberSaveable { mutableStateOf(false) }
    var showAddCheckin by rememberSaveable { mutableStateOf(false) }

    ReadingColumn(modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            // The navigation host already pads for the system bars.
            contentWindowInsets = WindowInsets(0),
            topBar = { BackBar(actions.onBack) },
            floatingActionButton = {
                FloatingActionButton(onClick = actions.onNewEntry) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_entry))
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                if (state.loaded && state.items.isEmpty()) {
                    // Nothing yet: the message is centered in the space below the date and the mood row.
                    CenteredRemainder(
                        bottomInset = FabClearance,
                        message = { EmptyDay() },
                        modifier = Modifier.testTag("dayList").padding(horizontal = Spacing.Md),
                    ) {
                        DateHeader(state.date, Modifier.padding(bottom = Spacing.Md))
                        MoodRow(state, { showMoodPicker = true }, { showAddCheckin = true })
                    }
                } else {
                    // Opens at the top in either order. The bottom padding clears the + button.
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("dayList"),
                        contentPadding = PaddingValues(start = Spacing.Md, end = Spacing.Md, bottom = FabClearance),
                    ) {
                        item { DateHeader(state.date, Modifier.padding(bottom = Spacing.Md)) }
                        item {
                            MoodRow(
                                state = state,
                                onChange = { showMoodPicker = true },
                                onCheckIn = { showAddCheckin = true },
                                modifier = Modifier.padding(bottom = Spacing.Md),
                            )
                        }
                        if (state.loaded) timelineItems(state.items, timeFormat, actions.timeline)
                    }
                }
            }
        }
    }

    if (showMoodPicker) {
        MoodPickerDialog(
            current = state.dayMood.takeIf { state.isExplicit },
            onPick = {
                actions.onSetDayMood(it)
                showMoodPicker = false
            },
            onUseLatest = {
                actions.onClearDayMood()
                showMoodPicker = false
            },
            onDismiss = { showMoodPicker = false },
        )
    }
    if (showAddCheckin) {
        AddCheckinDialog(
            date = state.date,
            clock = clock,
            timeFormat = timeFormat,
            onAdd = { level, time ->
                actions.onAddCheckin(level, time)
                showAddCheckin = false
            },
            onDismiss = { showAddCheckin = false },
        )
    }
}

/** A slim bar with only the back button; the date is a header of the list, below it. */
@Composable
private fun BackBar(onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(MinTouchTarget).padding(start = Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
    }
}

/**
 * The day's mood and what to do with it, in one row: its face and name on a band tinted with the mood, with the
 * source of the mood and the counts of the day as its caption, then a "Change" chip (set it for the day, or
 * follow the latest check-in again) and a "Check in" chip (add a check-in).
 */
@Composable
private fun MoodRow(
    state: DayUi,
    onChange: () -> Unit,
    onCheckIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        MoodBand(state)
        Row(
            Modifier.padding(top = Spacing.Sm).testTag("dayMoodChips"),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            AssistChip(onClick = onChange, label = { Text(stringResource(R.string.day_mood_change)) })
            AssistChip(onClick = onCheckIn, label = { Text(stringResource(R.string.day_mood_checkin)) })
        }
    }
}

@Composable
private fun MoodBand(state: DayUi) {
    val mood = state.dayMood?.let { MoodLevels.of(it) }
    val title = mood?.let { stringResource(it.nameRes) } ?: stringResource(R.string.day_mood_none)
    val source =
        when {
            mood == null -> stringResource(R.string.day_mood_none_hint)
            state.isExplicit -> stringResource(R.string.day_mood_set)
            else -> stringResource(R.string.day_mood_auto)
        }
    val caption =
        if (state.items.isEmpty()) source else stringResource(R.string.day_mood_caption, source, counts(state))
    val description = stringResource(R.string.day_mood_row_description, title, caption)
    val palette = moodPalette()
    val tint = mood?.let { palette.of(it.level).soft } ?: MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("dayMoodCard")
            .clip(RoundedCornerShape(MoodBandCorner))
            .background(tint)
            .semantics { contentDescription = description }
            .padding(Spacing.Md)
            .heightIn(min = MinTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        // The merged row says the mood, so the face is hidden from screen readers.
        if (mood != null) {
            MoodFace(mood.level, MoodBandFaceSize, decorative = true)
        } else {
            Text(text = "·", fontSize = 36.sp, modifier = Modifier.clearAndSetSemantics {})
        }
        Column(Modifier.clearAndSetSemantics {}) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(caption, style = DaylineType.time, color = mutedOnMoodTint(MaterialTheme.colorScheme))
        }
    }
}

/** "3 entries · 5 check-ins": an entry's linked mood counts as a check-in. */
@Composable
private fun counts(state: DayUi): String {
    val entries = state.items.count { it is DayItem.EntryItem }
    val checkins =
        state.items.count { it is DayItem.MoodCheckinItem || (it is DayItem.EntryItem && it.moodLevel != null) }
    return stringResource(
        R.string.day_summary,
        pluralStringResource(R.plurals.strip_entries, entries, entries),
        pluralStringResource(R.plurals.day_checkin_count, checkins, checkins),
    )
}

@Composable
private fun EmptyDay(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.testTag("emptyDay"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            text = stringResource(R.string.day_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.day_empty_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Five moods to set for the whole day, and a way back to following the latest check-in. */
@Composable
private fun MoodPickerDialog(
    current: Int?,
    onPick: (Int) -> Unit,
    onUseLatest: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.day_mood_picker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                MoodChoiceRow(selected = current, onSelect = onPick)
                TextButton(onClick = onUseLatest, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.day_mood_use_latest))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Adds a check-in for [date] at a chosen time. Nothing later than now is accepted on today. */
@Composable
private fun AddCheckinDialog(
    date: LocalDate,
    clock: Clock,
    timeFormat: TimeOfDayFormatter,
    onAdd: (Int, LocalTime?) -> Unit,
    onDismiss: () -> Unit,
) {
    var level by rememberSaveable { mutableStateOf<Int?>(null) }
    // Null until the user picks a time: then the check-in is at now, to the second, read when it is added.
    var pickedMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val picked = pickedMinutes?.let { LocalTime.of(it / MINUTES_PER_HOUR, it % MINUTES_PER_HOUR) }
    // The clock is read each time a time is checked, so it is never older than the check.
    val isAllowed: (LocalTime) -> Boolean = {
        val now = LocalDateTime.now(clock)
        date != now.toLocalDate() || !it.isAfter(now.toLocalTime())
    }
    val shown = picked ?: LocalDateTime.now(clock).toLocalTime()
    val timeText = stringResource(R.string.day_add_checkin_time, timeFormat.format(shown))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.day_add_checkin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                MoodChoiceRow(selected = level, onSelect = { level = it })
                TextButton(onClick = { pickingTime = true }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(timeText)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { level?.let { onAdd(it, picked) } },
                enabled = level != null && (picked == null || isAllowed(picked)),
            ) {
                Text(stringResource(R.string.day_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (pickingTime) {
        TimePickerDialog(
            title = stringResource(R.string.day_add_checkin_title),
            initial = shown,
            isAllowed = isAllowed,
            onConfirm = {
                pickedMinutes = it.hour * MINUTES_PER_HOUR + it.minute
                pickingTime = false
            },
            onDismiss = { pickingTime = false },
        )
    }
}
