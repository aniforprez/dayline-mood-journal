package com.dayline.app.ui.day

import com.dayline.app.data.DeletedEntry
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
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

/** Delete and Undo for the timeline, shared by the Home and Day view models. */
class TimelineDeleter(
    private val repository: JournalRepository,
    private val scope: CoroutineScope,
) {
    private val channel = Channel<DeletedItem>(Channel.BUFFERED)

    /** One item per delete, in order. */
    val deletions: Flow<DeletedItem> = channel.receiveAsFlow()

    /** Deletes entry [id], keeping its check-in; does nothing if it is already gone. */
    fun deleteEntry(id: Long): Job =
        scope.launch { repository.deleteEntryForUndo(id)?.let { channel.send(DeletedItem.Entry(it)) } }

    fun deleteCheckin(id: Long): Job =
        scope.launch { repository.deleteCheckinForUndo(id)?.let { channel.send(DeletedItem.Checkin(it)) } }

    fun delete(item: DayItem): Job =
        when (item) {
            is DayItem.EntryItem -> deleteEntry(item.entry.id)
            is DayItem.MoodCheckinItem -> deleteCheckin(item.id)
        }

    fun undo(item: DeletedItem): Job =
        scope.launch {
            when (item) {
                is DeletedItem.Entry -> repository.restoreEntry(item.deleted)
                is DeletedItem.Checkin -> repository.restoreCheckin(item.checkin)
            }
        }
}
