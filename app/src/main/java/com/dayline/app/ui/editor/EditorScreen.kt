package com.dayline.app.ui.editor

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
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
    /** Leaves the editor, to the previous screen. */
    val onClose: () -> Unit = {},
)

/** New entry on [date] when [entryId] is null, otherwise the editor for that entry. */
@Composable
fun EditorRoute(
    entryId: Long?,
    date: LocalDate,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel = viewModel(factory = rememberEditorViewModelFactory(entryId, date)),
) {
    val actions =
        remember(viewModel, onClose) {
            EditorActions(
                onTextChange = viewModel::onTextChange,
                onDateChange = viewModel::onDateChange,
                onTimeChange = viewModel::onTimeChange,
                onChoiceChange = viewModel::onChoiceChange,
                onSave = { viewModel.save() },
                onDiscard = viewModel::discard,
                onClose = onClose,
            )
        }
    EditorContent(viewModel.ui, actions, LocalContext.current.services.clock, modifier)
}

@Composable
private fun rememberEditorViewModelFactory(
    entryId: Long?,
    date: LocalDate,
): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services, entryId, date) {
        EditorViewModel.factory(services.repository, services.clock, services.draftStore, entryId, date)
    }
}

/**
 * Stateless editor. Back, the up button and the system back gesture all ask before dropping unsaved changes.
 * The text area scrolls and Save stays pinned above the keyboard. While a save is running, leaving waits for it
 * (the screen closes by itself when it is done) and nothing is asked. The pickers read [clock] when they open
 * and when they check a choice, never an earlier reading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorContent(
    ui: EditorUi,
    actions: EditorActions,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val unsaved = ui.hasChanges && !ui.saved && !ui.saving
    val currentOnClose by rememberUpdatedState(actions.onClose)
    // Save returns to the previous screen.
    LaunchedEffect(ui.saved) { if (ui.saved) currentOnClose() }
    val leave = {
        when {
            ui.saving -> Unit
            unsaved -> askDiscard = true
            else -> actions.onClose()
        }
    }
    // While saving, back is swallowed: the screen closes by itself when the save is done.
    BackHandler(enabled = unsaved || ui.saving, onBack = leave)

    Column(modifier.fillMaxSize().imePadding()) {
        EditorTopBar(ui.isNew, onBack = leave)
        when (ui.status) {
            EditorStatus.LOADING -> Box(Modifier.weight(1f))
            EditorStatus.NOT_FOUND -> NotFound(actions.onClose, Modifier.weight(1f))
            EditorStatus.READY -> Form(ui, actions, clock, Modifier.weight(1f))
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
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DateTimeRow(ui, actions, clock, timeFormat)
            MoodSection(ui, actions.onChoiceChange, timeFormat)
            OutlinedTextField(
                value = ui.text,
                onValueChange = actions.onTextChange,
                label = { Text(stringResource(R.string.editor_text_label)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).testTag("entryText"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { pickDate = true },
            modifier = Modifier.weight(1f).heightIn(min = MinTouchTarget).testTag("dateButton"),
        ) { Text(stringResource(R.string.editor_date, dateText)) }
        OutlinedButton(
            onClick = { pickTime = true },
            modifier = Modifier.weight(1f).heightIn(min = MinTouchTarget).testTag("timeButton"),
        ) { Text(stringResource(R.string.editor_time, timeFormat.format(ui.time))) }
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
                val emoji = MoodLevels.of(option.level)?.emoji.orEmpty()
                val time = timeFormat.format(option.time)
                val label =
                    if (option.linkedElsewhere) {
                        stringResource(R.string.editor_mood_option_moves, emoji, time)
                    } else {
                        stringResource(R.string.editor_mood_option, emoji, time)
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
