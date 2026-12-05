package com.dayline.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.data.CheckinChoice
import com.dayline.app.services
import com.dayline.app.ui.common.DatePickerDialog
import com.dayline.app.ui.common.TimePickerDialog
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.mood.MoodChoiceRow
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.DaylineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val MinTouchTarget = 48.dp
private val ScreenPadding = 16.dp

/** What the editor can do. */
class EditorActions(
    val onTextChange: (String) -> Unit = {},
    val onDateChange: (LocalDate) -> Unit = {},
    val onTimeChange: (LocalTime) -> Unit = {},
    val onChoiceChange: (CheckinChoice) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    /** Called when a save is done and written, just before [onClose]; it may suspend, and [onClose] waits for it. */
    val onSaved: suspend (SavedEntry) -> Unit = {},
    /** Leaves the editor, to the screen it was opened over. */
    val onClose: () -> Unit = {},
)

/**
 * The editor of [session]: a new entry on a date, or the existing entry, in a drawer. Its view model is the
 * session's own, from [sessions] (kept across rotation, released when the session ends), so a new entry never
 * meets the state of one that was saved before.
 */
@Composable
fun EditorRoute(
    session: EditorSession,
    modifier: Modifier = Modifier,
    sessions: EditorSessions = viewModel(),
    viewModel: EditorViewModel = rememberSessionViewModel(session, sessions),
) {
    val actions = remember(viewModel, session) { editorActions(viewModel, session) }
    EditorContent(
        ui = viewModel.ui,
        actions = actions,
        clock = LocalContext.current.services.clock,
        modifier = modifier,
        closeRequests = session.closeRequests,
    )
}

/** What the editor of [session] can do, wired to its [viewModel]. */
fun editorActions(
    viewModel: EditorViewModel,
    session: EditorSession,
) = EditorActions(
    onTextChange = viewModel::onTextChange,
    onDateChange = viewModel::onDateChange,
    onTimeChange = viewModel::onTimeChange,
    onChoiceChange = viewModel::onChoiceChange,
    onSave = viewModel::save,
    onDiscard = viewModel::discard,
    onClose = session.onClose,
)

@Composable
private fun rememberSessionViewModel(
    session: EditorSession,
    sessions: EditorSessions,
): EditorViewModel {
    val services = LocalContext.current.services
    return remember(session.id, sessions) {
        val entryId = (session.target as? EditorTarget.Entry)?.id
        val date = (session.target as? EditorTarget.New)?.date ?: LocalDate.now(services.clock)
        sessions.obtain(session.id) { handle ->
            EditorViewModel(services.repository, services.clock, handle, services.draftStore, entryId, date)
        }
    }
}

/**
 * Stateless editor. Back, the up button, the system back gesture and every other close request ([closeRequests]:
 * the drawer's scrim and a drag down) all ask before dropping unsaved changes. The text area scrolls and Save stays
 * pinned above the keyboard. While a save is running, leaving waits for it (the editor closes by itself when it is
 * done) and nothing is asked. The pickers read [clock] when they open and when they check a choice, never an
 * earlier reading. Nothing takes the focus by itself: the user taps the text field to type.
 */
@Suppress("CyclomaticComplexMethod") // One screen's close rules (save, back, requests, saving); see the KDoc.
@Composable
fun EditorContent(
    ui: EditorUi,
    actions: EditorActions,
    clock: Clock,
    modifier: Modifier = Modifier,
    closeRequests: Flow<Unit> = emptyFlow(),
) {
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val unsaved = ui.hasChanges && !ui.saved && !ui.saving
    val currentOnClose by rememberUpdatedState(actions.onClose)
    val currentOnSaved by rememberUpdatedState(actions.onSaved)
    // Save returns to the screen below, after telling it which entry was written.
    LaunchedEffect(ui.saved) {
        if (ui.saved) {
            ui.savedEntry?.let { currentOnSaved(it) }
            currentOnClose()
        }
    }
    val leave = {
        when {
            ui.saving -> Unit
            unsaved -> askDiscard = true
            else -> actions.onClose()
        }
    }
    val currentLeave by rememberUpdatedState(leave)
    LaunchedEffect(closeRequests) { closeRequests.collect { currentLeave() } }
    // While saving, back is swallowed: the screen closes by itself when the save is done.
    BackHandler(enabled = unsaved || ui.saving, onBack = leave)

    Column(modifier.fillMaxSize()) {
        EditorTopBar(ui.isNew, onBack = leave)
        val body = Modifier.weight(1f)
        when (ui.status) {
            EditorStatus.LOADING -> Box(body)
            EditorStatus.NOT_FOUND -> NotFound(actions.onClose, body)
            EditorStatus.READY -> Form(ui, actions, clock, body)
        }
    }
    if (askDiscard && !ui.saving) {
        DiscardDialog(
            onKeepEditing = { askDiscard = false },
            onDiscard = {
                askDiscard = false
                actions.onDiscard()
                actions.onClose()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(
    isNew: Boolean,
    onBack: () -> Unit,
) {
    TopAppBar(
        title = {
            val title = if (isNew) R.string.editor_title_new else R.string.editor_title_edit
            Text(stringResource(title), modifier = Modifier.semantics { heading() })
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
        windowInsets = WindowInsets(0),
        // The drawer's own surface shows through, so the header is not a lighter band.
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

@Composable
private fun DiscardDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.editor_discard_confirm)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.editor_keep_editing)) } },
    )
}

@Composable
private fun NotFound(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(ScreenPadding).testTag("entryNotFound"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(R.string.editor_not_found_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.editor_not_found_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.back))
        }
    }
}

@Composable
private fun Form(
    ui: EditorUi,
    actions: EditorActions,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val timeFormat = rememberTimeFormatter()
    // The cursor starts at the end of the text (an entry being edited), and the user's own edits keep it.
    var field by remember { mutableStateOf(TextFieldValue(ui.text, TextRange(ui.text.length))) }
    if (field.text != ui.text) field = TextFieldValue(ui.text, TextRange(ui.text.length))
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DateTimeRow(ui, actions, clock, timeFormat)
            MoodSection(ui, actions.onChoiceChange, timeFormat)
            val label = stringResource(R.string.editor_text_label)
            // A soft card, no border and no floating label: the label is the placeholder while the field is empty.
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    actions.onTextChange(it.text)
                },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp)
                        .testTag("entryText")
                        .semantics { contentDescription = label },
                textStyle = DaylineType.entryText.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        if (field.text.isEmpty()) {
                            Text(
                                text = label,
                                style = DaylineType.entryText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
            if (ui.saveFailed) {
                Text(
                    text = stringResource(R.string.editor_save_error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("saveError"),
                )
            }
            if (ui.saveInFuture) {
                Text(
                    text = stringResource(R.string.editor_save_future),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("saveFutureError"),
                )
            }
        }
        Button(
            onClick = actions.onSave,
            enabled = ui.canSave,
            modifier = Modifier.fillMaxWidth().padding(ScreenPadding).heightIn(min = MinTouchTarget),
        ) {
            Text(stringResource(R.string.editor_save))
        }
    }
}

/** A date or time on its button, in the larger 16 sp title style, on one line (cut with an ellipsis, never wrapped). */
@Composable
private fun ButtonValue(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DateTimeRow(
    ui: EditorUi,
    actions: EditorActions,
    clock: Clock,
    timeFormat: TimeOfDayFormatter,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateText =
        remember(ui.date, locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(ui.date)
        }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val timeText = timeFormat.format(ui.time)
    // The buttons show just the value; screen readers still hear which is which.
    val dateName = stringResource(R.string.editor_date, dateText)
    val timeName = stringResource(R.string.editor_time, timeText)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { pickDate = true },
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = MinTouchTarget)
                    .semantics { contentDescription = dateName }
                    .testTag("dateButton"),
        ) { ButtonValue(dateText) }
        OutlinedButton(
            onClick = { pickTime = true },
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = MinTouchTarget)
                    .semantics { contentDescription = timeName }
                    .testTag("timeButton"),
        ) { ButtonValue(timeText) }
    }
    if (pickDate) {
        DatePickerDialog(
            initial = ui.date,
            maxDate = remember { LocalDate.now(clock) },
            onConfirm = {
                actions.onDateChange(it)
                pickDate = false
            },
            onDismiss = { pickDate = false },
        )
    }
    if (pickTime) {
        TimePickerDialog(
            title = stringResource(R.string.editor_change_time),
            initial = ui.time,
            isAllowed = {
                val now = LocalDateTime.now(clock)
                ui.date != now.toLocalDate() || !it.isAfter(now.toLocalTime())
            },
            onConfirm = {
                actions.onTimeChange(it)
                pickTime = false
            },
            onDismiss = { pickTime = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodSection(
    ui: EditorUi,
    onChoice: (CheckinChoice) -> Unit,
    timeFormat: TimeOfDayFormatter,
) {
    Column(Modifier.fillMaxWidth().testTag("moodSection"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.editor_mood_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = ui.choice == CheckinChoice.None,
                onClick = { onChoice(CheckinChoice.None) },
                label = { Text(stringResource(R.string.editor_mood_none)) },
            )
            ui.options.forEach { option ->
                val mood = MoodLevels.of(option.level)?.let { stringResource(it.nameRes) }.orEmpty()
                val time = timeFormat.format(option.time)
                val label =
                    if (option.linkedElsewhere) {
                        stringResource(R.string.editor_mood_option_moves, mood, time)
                    } else {
                        stringResource(R.string.editor_mood_option, mood, time)
                    }
                FilterChip(
                    selected = ui.choice == CheckinChoice.Attach(option.id),
                    onClick = { onChoice(CheckinChoice.Attach(option.id)) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("checkinOption"),
                )
            }
        }
        Text(
            stringResource(R.string.editor_mood_new_heading, timeFormat.format(ui.time)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MoodChoiceRow(
            selected = (ui.choice as? CheckinChoice.New)?.level,
            onSelect = { onChoice(CheckinChoice.New(it)) },
            descriptionFor = { stringResource(R.string.editor_mood_new_option, it) },
        )
    }
}
