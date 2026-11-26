package com.dayline.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.TimelineOrder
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
     * Merges one day's [entries] and [checkins] into a single list, oldest first or, for
     * [TimelineOrder.NEWEST_FIRST], exactly that list reversed. A check-in linked to an entry in [entries] has no
     * row of its own: its level shows on the entry. One linked to an entry on another day stays a row so it never
     * vanishes from its own day. Ties keep a stable order (check-ins before entries, then input order) when oldest
     * first, and the mirror of it when newest first. Which check-in is the latest of the day is decided elsewhere
     * (`MoodResolver`), from the check-ins, never from this list.
     */
    fun build(
        entries: List<EntryEntity>,
        checkins: List<MoodCheckinEntity>,
        order: TimelineOrder = TimelineOrder.OLDEST_FIRST,
    ): List<DayItem> {
        val entryIds = entries.mapTo(HashSet()) { it.id }
        val levelByEntry = checkins.filter { it.entryId != null }.associate { it.entryId to it.level }
        val rows =
            checkins
                .filter { it.entryId == null || it.entryId !in entryIds }
                .map { DayItem.MoodCheckinItem(it.id, it.level, it.time, it.entryId) }
        val cards = entries.map { DayItem.EntryItem(it, levelByEntry[it.id]) }
        val oldestFirst = (rows + cards).sortedBy { it.time }
        return if (order == TimelineOrder.NEWEST_FIRST) oldestFirst.asReversed().toList() else oldestFirst
    }
}

/** What the timeline can do with its items. */
class TimelineActions(
    val onOpenEntry: (Long) -> Unit = {},
    val onDelete: (DayItem) -> Unit = {},
)

private val RowMinHeight = 48.dp
private val EntryDotSize = 12.dp
private val EntryGap = 12.dp
private val MoodGap = 8.dp
private val CheckinEmojiSize = 18.dp
private const val ENTRY_PREVIEW_LINES = 8
private const val NOW_KEY = "now"

/**
 * The open timeline of a day, as rows of a lazy list: no cards. A line in the left gutter joins the nodes (a
 * check-in's mood emoji, or an entry's dot) and runs only from the first to the last; a lone node has none.
 * [items] are already in the order to show. [now], for Home, is one more node, drawn by the caller: it goes
 * after the items, or before them when [nowFirst]; it is given its [TimelinePosition] and [modifier].
 * Long-press (or the accessibility action) deletes; an entry opens on tap. [modifier] goes on every row.
 */
@Suppress("UnstableCollections") // A day's items; the rows are keyed.
fun LazyListScope.timelineItems(
    items: List<DayItem>,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
    now: (@Composable (TimelinePosition, Modifier) -> Unit)? = null,
    nowFirst: Boolean = false,
) {
    val count = items.size + if (now != null) 1 else 0
    val firstIndex = if (now != null && nowFirst) 1 else 0

    fun positionOf(index: Int) = TimelinePosition(hasAbove = index > 0, hasBelow = index < count - 1)
    if (now != null && nowFirst) item(key = NOW_KEY, contentType = NOW_KEY) { now(positionOf(0), modifier) }
    itemsIndexed(items, key = { _, item -> item.key }, contentType = { _, item -> item::class }) { index, item ->
        val position = positionOf(firstIndex + index)
        when (item) {
            is DayItem.MoodCheckinItem -> CheckinRow(item, timeFormat, position, { actions.onDelete(item) }, modifier)
            is DayItem.EntryItem ->
                EntryRow(
                    item = item,
                    timeFormat = timeFormat,
                    position = position,
                    onOpen = { actions.onOpenEntry(item.entry.id) },
                    onDelete = { actions.onDelete(item) },
                    modifier = modifier,
                )
        }
    }
    if (now != null && !nowFirst) item(key = NOW_KEY, contentType = NOW_KEY) { now(positionOf(count - 1), modifier) }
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

/** A check-in: its mood emoji is the node, then "time · mood name". */
@Composable
private fun CheckinRow(
    item: DayItem.MoodCheckinItem,
    timeFormat: TimeOfDayFormatter,
    position: TimelinePosition,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var nodeCenterY by remember { mutableFloatStateOf(0f) }
    val mood = MoodLevels.of(item.level)
    val moodName = mood?.let { stringResource(it.nameRes) }.orEmpty()
    val time = timeFormat.format(item.time)
    val description = stringResource(R.string.timeline_checkin_description, moodName, time)
    val deleteLabel = stringResource(R.string.timeline_delete)
    Box(modifier.testTag("timelineCheckin").timelineLine(position, timelineLineColor) { nodeCenterY }) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = RowMinHeight)
                    .onSizeChanged { nodeCenterY = it.height / 2f }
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
                    },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NodeSlot {
                Box(
                    Modifier
                        .testTag("timelineNode")
                        .size(TimelineNodeSlot)
                        .nodeBackdrop(MaterialTheme.colorScheme.background)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = mood?.emoji.orEmpty(), fontSize = fixedSp(CheckinEmojiSize))
                }
            }
            Text(
                text = stringResource(R.string.timeline_checkin_summary, time, moodName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DeleteMenu(menuOpen, { menuOpen = false }, onDelete)
    }
}

/** An entry: a filled dot as the node, its time and linked mood emoji, then its text on the page. */
@Composable
private fun EntryRow(
    item: DayItem.EntryItem,
    timeFormat: TimeOfDayFormatter,
    position: TimelinePosition,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var nodeCenterY by remember { mutableFloatStateOf(0f) }
    val deleteLabel = stringResource(R.string.timeline_delete)
    val mood = item.moodLevel?.let { MoodLevels.of(it) }
    val dotColor = MaterialTheme.colorScheme.primary
    Box(modifier.testTag("timelineEntry").timelineLine(position, timelineLineColor) { nodeCenterY }) {
        Column(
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
                }.padding(bottom = EntryGap),
        ) {
            Row(
                Modifier.heightIn(min = RowMinHeight).onSizeChanged { nodeCenterY = it.height / 2f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NodeSlot {
                    Box(Modifier.testTag("timelineNode").size(EntryDotSize).background(dotColor, CircleShape))
                }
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
                                .padding(start = MoodGap)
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
                modifier = Modifier.padding(start = TimelineGutter),
            )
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
