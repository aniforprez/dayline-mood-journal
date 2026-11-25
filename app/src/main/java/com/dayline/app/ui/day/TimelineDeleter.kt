package com.dayline.app.ui.day

import com.dayline.app.data.DeletedEntry
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a delete removed, carrying everything Undo needs, so an Undo always refers to its own item. */
sealed interface DeletedItem {
    data class Entry(
        val deleted: DeletedEntry,
    ) : DeletedItem

    data class Checkin(
        val checkin: MoodCheckinEntity,
    ) : DeletedItem
}

/**
 * Delete and Undo for the timeline, shared by the Home and Day view models. Each deletion stays in [pending],
 * oldest first, until the screen reports it dismissed or it is undone, so it survives rotation and leaving and
 * returning to the screen, and a later deletion never takes an earlier one's Undo away.
 */
class TimelineDeleter(
    private val repository: JournalRepository,
    private val scope: CoroutineScope,
) {
    private val pendingState = MutableStateFlow<List<DeletedItem>>(emptyList())

    val pending: StateFlow<List<DeletedItem>> = pendingState.asStateFlow()

    /** Deletes entry [id], keeping its check-in; does nothing if it is already gone. */
    fun deleteEntry(id: Long): Job =
        scope.launch { repository.deleteEntryForUndo(id)?.let { add(DeletedItem.Entry(it)) } }

    fun deleteCheckin(id: Long): Job =
        scope.launch { repository.deleteCheckinForUndo(id)?.let { add(DeletedItem.Checkin(it)) } }

    private fun add(item: DeletedItem) = pendingState.update { it + item }

    /** The Undo for [item] is gone: its snackbar timed out or was dismissed. */
    fun dismiss(item: DeletedItem) = pendingState.update { it - item }

    fun delete(item: DayItem): Job =
        when (item) {
            is DayItem.EntryItem -> deleteEntry(item.entry.id)
            is DayItem.MoodCheckinItem -> deleteCheckin(item.id)
        }

    /** Puts the deleted item back; its Undo is spent, so it leaves [pending] at once. */
    fun undo(item: DeletedItem): Job {
        dismiss(item)
        return scope.launch {
            when (item) {
                is DeletedItem.Entry -> repository.restoreEntry(item.deleted)
                is DeletedItem.Checkin -> repository.restoreCheckin(item.checkin)
            }
        }
    }
}
