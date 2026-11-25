package com.dayline.app.ui.day

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dayline.app.R
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.mood.MoodLevels
import java.time.LocalTime

/** One line of a day's timeline: a check-in that has no entry on this day, or an entry. */
sealed interface DayItem {
    val time: LocalTime

    /** Stable and unique within a timeline. */
    val key: String

    data class MoodCheckinItem(
        val id: Long,
        val level: Int,
        override val time: LocalTime,
        val linkedEntryId: Long?,
    ) : DayItem {
        override val key: String get() = "c$id"
    }

    /** [moodLevel] is the level of the check-in linked to the entry, if it is on the same day. */
    data class EntryItem(
        val entry: EntryEntity,
        val moodLevel: Int?,
    ) : DayItem {
        override val time: LocalTime get() = entry.time
        override val key: String get() = "e${entry.id}"
    }
}

object TimelineBuilder {
    /**
     * Merges one day's [entries] and [checkins] into a single list, oldest first. A check-in linked to an entry
     * in [entries] has no row of its own: its level shows on the entry. One linked to an entry on another day
     * stays a row so it never vanishes from its own day. Ties keep a stable order: check-ins before entries,
     * then input order.
     */
    fun build(
        entries: List<EntryEntity>,
        checkins: List<MoodCheckinEntity>,
    ): List<DayItem> {
        val entryIds = entries.mapTo(HashSet()) { it.id }
        val levelByEntry = checkins.filter { it.entryId != null }.associate { it.entryId to it.level }
        val rows =
            checkins
                .filter { it.entryId == null || it.entryId !in entryIds }
                .map { DayItem.MoodCheckinItem(it.id, it.level, it.time, it.entryId) }
        val cards = entries.map { DayItem.EntryItem(it, levelByEntry[it.id]) }
        return (rows + cards).sortedBy { it.time }
    }
}

/** What the timeline can do with its items. */
class TimelineActions(
    val onOpenEntry: (Long) -> Unit = {},
    val onDelete: (DayItem) -> Unit = {},
)

private val MinTouchTarget = 48.dp
private val ItemGap = 12.dp
private const val ENTRY_PREVIEW_LINES = 8
private const val EMOJI_SIZE = 22

/**
 * Check-ins as small rows and entries as cards, interleaved by time. Long-press (or the accessibility action)
 * deletes.
 */
@Suppress("UnstableCollections")
@Composable
fun Timeline(
    items: List<DayItem>,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ItemGap)) {
        items.forEach { item ->
            key(item.key) {
                when (item) {
                    is DayItem.MoodCheckinItem -> CheckinRow(item, timeFormat, { actions.onDelete(item) })
                    is DayItem.EntryItem ->
                        EntryCard(item, timeFormat, { actions.onOpenEntry(item.entry.id) }, { actions.onDelete(item) })
                }
            }
        }
    }
}

@Composable
private fun DeleteMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.timeline_delete)) },
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}

@Composable
private fun CheckinRow(
    item: DayItem.MoodCheckinItem,
    timeFormat: TimeOfDayFormatter,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val mood = MoodLevels.of(item.level)
    val moodName = mood?.let { stringResource(it.nameRes) }.orEmpty()
    val time = timeFormat.format(item.time)
    val description = stringResource(R.string.timeline_checkin_description, moodName, time)
    val deleteLabel = stringResource(R.string.timeline_delete)
    Box(modifier.testTag("timelineCheckin")) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { menuOpen = true }) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        onLongClick(deleteLabel) {
                            menuOpen = true
                            true
                        }
                        customActions =
                            listOf(
                                CustomAccessibilityAction(deleteLabel) {
                                    onDelete()
                                    true
                                },
                            )
                    }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = mood?.emoji.orEmpty(), fontSize = EMOJI_SIZE.sp)
            Text(
                text = stringResource(R.string.timeline_checkin_summary, time, moodName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DeleteMenu(menuOpen, { menuOpen = false }, onDelete)
    }
}

@Composable
private fun EntryCard(
    item: DayItem.EntryItem,
    timeFormat: TimeOfDayFormatter,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val deleteLabel = stringResource(R.string.timeline_delete)
    val mood = item.moodLevel?.let { MoodLevels.of(it) }
    Box(modifier.testTag("timelineEntry")) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.timeline_open_entry),
                        onLongClickLabel = deleteLabel,
                        onLongClick = { menuOpen = true },
                        onClick = onOpen,
                    ).semantics {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(deleteLabel) {
                                    onDelete()
                                    true
                                },
                            )
                    },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = timeFormat.format(item.entry.time),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (mood != null) {
                        val moodName = stringResource(mood.nameRes)
                        Text(
                            text = mood.emoji,
                            modifier =
                                Modifier
                                    .testTag("entryMood")
                                    .semantics { contentDescription = moodName },
                        )
                    }
                }
                Text(
                    text = item.entry.text,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = ENTRY_PREVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DeleteMenu(menuOpen, { menuOpen = false }, onDelete)
    }
}

/**
 * Shows "deleted" with Undo for the oldest of the [pending] deletions, then the next one in turn. A deletion
 * leaves [pending] only when its snackbar times out or is dismissed ([onDismiss]) or Undo is tapped ([onUndo]);
 * if the screen is left or rotated the snackbar is simply shown again from the same list.
 */
@Suppress("UnstableCollections") // At most a few items; the snackbar effect is keyed on the first item, not the list.
@Composable
fun DeletionSnackbars(
    pending: List<DeletedItem>,
    snackbarHostState: SnackbarHostState,
    onUndo: (DeletedItem) -> Unit,
    onDismiss: (DeletedItem) -> Unit,
) {
    val resources = LocalResources.current
    val undoLabel = stringResource(R.string.undo)
    val currentOnUndo by rememberUpdatedState(onUndo)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val current = pending.firstOrNull()
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        val message =
            resources.getString(
                when (current) {
                    is DeletedItem.Entry -> R.string.timeline_entry_deleted
                    is DeletedItem.Checkin -> R.string.timeline_checkin_deleted
                },
            )
        // Long, because Undo is the only way back. Leaving the screen cancels this without choosing either.
        when (snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Long)) {
            SnackbarResult.ActionPerformed -> currentOnUndo(current)
            SnackbarResult.Dismissed -> currentOnDismiss(current)
        }
    }
}
