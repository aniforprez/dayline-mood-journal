package com.dayline.app.ui.day

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.home.LocalFaceFlights
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.nodeHiddenForFlight
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette
import java.time.LocalTime
import kotlin.math.roundToInt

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
private val CardCorner = 16.dp
private val CheckinFaceSize = 13.dp
private val CheckinNeutralFaceSize = 18.dp
private val FaceLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private const val ENTRY_PREVIEW_LINES = 8
private const val NOW_KEY = "now"
private const val DELETE_BODY_LINES = 3

/**
 * The timeline of a day, as rows of a lazy list. A line in the left gutter joins the nodes (a check-in's face on
 * a soft disc, or an entry's dot) and runs only from the first to the last; a lone node has none. An entry sits
 * in a borderless tinted card beside its dot, which is always the neutral `onSurfaceVariant` (on every screen, light
 * and dark, with or without a linked mood); a check-in stays a small row. With [moodColors], a linked mood tints an
 * entry's card (soft) and shows its face, and a check-in's disc is its mood's soft colour; without, Calendar's
 * neutral look: no face on the entry, a plain check-in face and a neutral card. [items] are already in the order
 * to show. [now], for Home, is one more node, drawn by the caller: it goes after the items, or before them when
 * [nowFirst]; it is given its [TimelinePosition] and [modifier]. Long-press (or the accessibility action)
 * deletes; an entry opens on tap. [modifier] goes on every row.
 */
fun LazyListScope.timelineItems(
    items: List<DayItem>,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
    now: (@Composable (TimelinePosition, Modifier) -> Unit)? = null,
    nowFirst: Boolean = false,
    moodColors: Boolean = true,
) {
    val count = items.size + if (now != null) 1 else 0
    val firstIndex = if (now != null && nowFirst) 1 else 0

    fun positionOf(index: Int) = rowPosition(index, count)
    if (now != null && nowFirst) {
        item(key = NOW_KEY, contentType = NOW_KEY) { now(positionOf(0), modifier.itemMotion(this)) }
    }
    itemsIndexed(items, key = { _, item -> item.key }, contentType = { _, item -> item::class }) { index, item ->
        // A new row grows in, a removed one fades out, and the rows around them slide to their new places.
        TimelineRow(item, positionOf(firstIndex + index), timeFormat, actions, moodColors, modifier.itemMotion(this))
    }
    if (now != null && !nowFirst) {
        item(key = NOW_KEY, contentType = NOW_KEY) { now(positionOf(count - 1), modifier.itemMotion(this)) }
    }
}

/**
 * The timeline of a day as a plain column, for a list that holds the whole day in one item (the Calendar's selected
 * day). The rows are the same as [timelineItems] gives, with the same actions; a removed row fades and shrinks away
 * from its place, and a new one fades and grows in. The rows shown at first are there at once. [rowModifier] goes on
 * every row.
 */
@Suppress("UnstableCollections") // One day's items: a few rows.
@Composable
fun TimelineColumn(
    items: List<DayItem>,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
    rowModifier: Modifier = Modifier,
    moodColors: Boolean = true,
) {
    val rows = remember { ShownRows(items) }
    Column(modifier) {
        rows.update(items).forEach { row ->
            key(row.item.key) {
                AnimatedVisibility(
                    visibleState = row.visible,
                    enter = fadeIn(Motion.spec(Motion.ITEM_MILLIS)) + expandVertically(Motion.spec(Motion.ITEM_MILLIS)),
                    exit = fadeOut(Motion.spec(Motion.ITEM_MILLIS)) + shrinkVertically(Motion.spec(Motion.ITEM_MILLIS)),
                ) {
                    TimelineRow(row.item, row.position, timeFormat, actions, moodColors, rowModifier)
                }
            }
        }
    }
}

/** A row of a [TimelineColumn]: its item, its place on the line, and whether it shows (false while it leaves). */
private class ShownRow(
    val item: DayItem,
    val position: TimelinePosition,
    val visible: MutableTransitionState<Boolean>,
)

/**
 * The rows a [TimelineColumn] shows for its items: the items' rows in order, plus each removed row at its old place
 * until it has finished leaving. A row that comes back (an undo) reuses its state, so it grows back from where it is.
 */
private class ShownRows(
    items: List<DayItem>,
) {
    private var last = items
    private var rows = items.mapIndexed { index, item -> ShownRow(item, rowPosition(index, items.size), visible()) }

    fun update(items: List<DayItem>): List<ShownRow> {
        if (items == last) return rows
        last = items
        val keys = items.mapTo(HashSet()) { it.key }
        val old = rows.associateBy { it.item.key }
        val next =
            items
                .mapIndexed { index, item ->
                    val visible = old[item.key]?.visible ?: visible(initially = false)
                    visible.targetState = true
                    ShownRow(item, rowPosition(index, items.size), visible)
                }.toMutableList()
        rows.forEachIndexed { index, row ->
            val gone = row.visible.isIdle && !row.visible.currentState
            if (row.item.key !in keys && !gone) {
                row.visible.targetState = false
                next.add(index.coerceAtMost(next.size), row)
            }
        }
        rows = next
        return next
    }

    private fun visible(initially: Boolean = true) = MutableTransitionState(initially)
}

private fun rowPosition(
    index: Int,
    count: Int,
) = TimelinePosition(hasAbove = index > 0, hasBelow = index < count - 1)

/** One item's row, a check-in's or an entry's, with its actions. */
@Composable
private fun TimelineRow(
    item: DayItem,
    position: TimelinePosition,
    timeFormat: TimeOfDayFormatter,
    actions: TimelineActions,
    moodColors: Boolean,
    modifier: Modifier = Modifier,
) {
    when (item) {
        is DayItem.MoodCheckinItem ->
            CheckinRow(item, timeFormat, position, moodColors, { actions.onDelete(item) }, modifier)
        is DayItem.EntryItem ->
            EntryRow(
                item = item,
                timeFormat = timeFormat,
                position = position,
                moodColors = moodColors,
                onOpen = { actions.onOpenEntry(item.entry.id) },
                onDelete = { actions.onDelete(item) },
                modifier = modifier,
            )
    }
}

/** The motion of a timeline row in its lazy list: fade in, slide to its place, fade out. */
private fun Modifier.itemMotion(scope: LazyItemScope): Modifier =
    with(scope) {
        animateItem(
            fadeInSpec = Motion.spec(Motion.ITEM_MILLIS),
            placementSpec = Motion.spec(Motion.ITEM_MILLIS),
            fadeOutSpec = Motion.spec(Motion.ITEM_MILLIS),
        )
    }

/** The question asked before a long-press deletes: [title], then [body] (what would go), Delete or Cancel. */
@Composable
private fun DeleteConfirmDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, maxLines = DELETE_BODY_LINES, overflow = TextOverflow.Ellipsis) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) { Text(stringResource(R.string.timeline_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A check-in: its face on a soft disc of its mood's colour is the node, then "time · mood name". */
@Composable
private fun CheckinRow(
    item: DayItem.MoodCheckinItem,
    timeFormat: TimeOfDayFormatter,
    position: TimelinePosition,
    moodColors: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Saved with the screen, so the question is still there after a rotation.
    var confirmOpen by rememberSaveable { mutableStateOf(false) }
    var nodeCenterY by remember { mutableFloatStateOf(0f) }
    val mood = MoodLevels.of(item.level)
    val palette = moodPalette()
    val disc = if (moodColors) mood?.let { palette.of(it.level).soft } else null
    val moodName = mood?.let { stringResource(it.nameRes) }.orEmpty()
    val time = timeFormat.format(item.time)
    val description = stringResource(R.string.timeline_checkin_description, moodName, time)
    val deleteLabel = stringResource(R.string.timeline_delete)
    val flights = LocalFaceFlights.current
    // A node new to the screen may claim a waiting face before anything else, so it is hidden from its first frame.
    if (flights != null) remember(flights, item.id) { flights.nodeComposed(item.id, item.level) }
    // The node stays invisible while a face flies to it, then shows. It reports where it is, for the flight.
    val flying = flights?.isFlying(item.id) == true
    val reportsBounds = flights != null && (flying || flights.watching)
    if (flights != null) DisposableEffect(flights, item.id) { onDispose { flights.nodeGone(item.id) } }
    Box(modifier.testTag("timelineCheckin").timelineLine(position, timelineLineColor) { nodeCenterY }) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = RowMinHeight)
                    .onSizeChanged { nodeCenterY = it.height / 2f }
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { confirmOpen = true }) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        onLongClick(deleteLabel) {
                            confirmOpen = true
                            true
                        }
                        // The same question as a long press: nothing is deleted without it.
                        customActions =
                            listOf(
                                CustomAccessibilityAction(deleteLabel) {
                                    confirmOpen = true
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
                        .then(
                            if (reportsBounds) {
                                Modifier.onGloballyPositioned { flights.nodePositioned(item.id, it.boundsInRoot()) }
                            } else {
                                Modifier
                            },
                        ).alpha(if (flying) 0f else 1f)
                        .nodeBackdrop(disc ?: MaterialTheme.colorScheme.background)
                        .clearAndSetSemantics { nodeHiddenForFlight = flying },
                    contentAlignment = Alignment.Center,
                ) {
                    // A fixed line height as well as a fixed size, so a large font setting cannot push the face
                    // out of its disc.
                    val faceSize = fixedSp(if (disc != null) CheckinFaceSize else CheckinNeutralFaceSize)
                    Text(
                        text = mood?.emoji.orEmpty(),
                        style =
                            TextStyle(
                                fontSize = faceSize,
                                lineHeight = faceSize,
                                lineHeightStyle = FaceLineHeight,
                            ),
                    )
                }
            }
            Text(
                text = stringResource(R.string.timeline_checkin_summary, time, moodName),
                style = DaylineType.time,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (confirmOpen) {
            DeleteConfirmDialog(
                title = stringResource(R.string.timeline_delete_checkin_title),
                body = stringResource(R.string.timeline_delete_checkin_body, mood?.emoji.orEmpty(), moodName, time),
                onConfirm = onDelete,
                onDismiss = { confirmOpen = false },
            )
        }
    }
}

/**
 * An entry: a borderless tinted card (its linked mood's soft colour, else a neutral tint) holding its time, 4 dp
 * above its text. The dot is the node, in the gutter and level with the time, always the neutral colour so it stays
 * distinct from the line (`outline`) and never competes with the card's tint.
 */
@Composable
private fun EntryRow(
    item: DayItem.EntryItem,
    timeFormat: TimeOfDayFormatter,
    position: TimelinePosition,
    moodColors: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Saved with the screen, so the question is still there after a rotation.
    var confirmOpen by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    val cardPadding = with(density) { Spacing.Sm.toPx() }
    // Until the time line is measured, the middle of one at the normal font size.
    var nodeCenterY by remember { mutableFloatStateOf(with(density) { (Spacing.Sm + TimeRowHeight / 2).toPx() }) }
    val deleteLabel = stringResource(R.string.timeline_delete)
    val mood = if (moodColors) item.moodLevel?.let { MoodLevels.of(it) } else null
    val palette = moodPalette()
    val moodColor = mood?.let { palette.of(it.level) }
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    // A late-arriving mood tints the card gradually, so it never flashes.
    val cardColor by animateColorAsState(
        moodColor?.soft ?: MaterialTheme.colorScheme.surfaceContainer,
        Motion.spec(Motion.ITEM_MILLIS),
        label = "cardColor",
    )
    Box(modifier.testTag("timelineEntry").timelineLine(position, timelineLineColor) { nodeCenterY }) {
        Column(
            Modifier
                .padding(start = TimelineGutter, bottom = Spacing.Sm)
                .fillMaxWidth()
                .testTag("entryCard")
                .clip(RoundedCornerShape(CardCorner))
                .background(cardColor)
                .combinedClickable(
                    onClickLabel = stringResource(R.string.timeline_open_entry),
                    onLongClickLabel = deleteLabel,
                    onLongClick = { confirmOpen = true },
                    onClick = onOpen,
                ).semantics {
                    // The same question as a long press: nothing is deleted without it.
                    customActions =
                        listOf(
                            CustomAccessibilityAction(deleteLabel) {
                                confirmOpen = true
                                true
                            },
                        )
                }.padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            Row(
                Modifier.onSizeChanged { nodeCenterY = cardPadding + it.height / 2f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = timeFormat.format(item.entry.time),
                    style = DaylineType.time,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (mood != null) {
                    val moodName = stringResource(mood.nameRes)
                    Text(
                        text = mood.emoji,
                        style = DaylineType.time,
                        modifier =
                            Modifier
                                .padding(start = Spacing.Sm)
                                .testTag("entryMood")
                                .semantics { contentDescription = moodName },
                    )
                }
            }
            Text(
                text = item.entry.text,
                style = DaylineType.entryText,
                maxLines = ENTRY_PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .offset {
                    IntOffset(
                        (TimelineLineCenter - EntryDotSize / 2).roundToPx(),
                        (nodeCenterY - EntryDotSize.toPx() / 2).roundToInt(),
                    )
                }.testTag("timelineNode")
                .size(EntryDotSize)
                .background(dotColor, CircleShape),
        )
        if (confirmOpen) {
            DeleteConfirmDialog(
                title = stringResource(R.string.timeline_delete_entry_title),
                body =
                    stringResource(
                        R.string.timeline_delete_entry_body,
                        timeFormat.format(item.entry.time),
                        item.entry.text
                            .lineSequence()
                            .firstOrNull { it.isNotBlank() }
                            .orEmpty()
                            .trim(),
                    ),
                onConfirm = onDelete,
                onDismiss = { confirmOpen = false },
            )
        }
    }
}

/** The height of the time line in a card, before the font is scaled. */
private val TimeRowHeight = 22.dp

/**
 * Shows "deleted" with Undo for the newest of the [pending] deletions. A newer deletion replaces the bar at once and
 * commits every older one ([onDismiss]), so only the newest can be undone. The newest leaves [pending] when its
 * snackbar times out or is dismissed ([onDismiss]) or Undo is tapped ([onUndo]). Leaving the screen or rotating
 * cancels the bar without choosing either: it is shown again from the same list and nothing is committed.
 */
@Suppress("UnstableCollections") // At most a few items; the snackbar effect is keyed on the newest item, not the list.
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
    val current = pending.lastOrNull()
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        // The bar of an older deletion is cancelled by this effect's start, so its deletion is committed here, never
        // left pending and never undone. Only this one still has an Undo.
        pending.filter { it != current }.forEach { currentOnDismiss(it) }
        val message =
            resources.getString(
                when (current) {
                    is DeletedItem.Entry -> R.string.timeline_entry_deleted
                    is DeletedItem.Checkin -> R.string.timeline_checkin_deleted
                },
            )
        when (snackbarHostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)) {
            SnackbarResult.ActionPerformed -> currentOnUndo(current)
            SnackbarResult.Dismissed -> currentOnDismiss(current)
        }
    }
}
