package com.dayline.app.data

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.dayline.app.DeviceClock
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.data.db.SearchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private const val MIN_LEVEL = 1
private const val MAX_LEVEL = 5

/** Callers compute [LocalDate] and [LocalTime] together from one `LocalDateTime.now()` in the system zone. */
@Suppress("TooManyFunctions")
class JournalRepository(
    private val db: AppDatabase,
    private val clock: Clock = DeviceClock,
) {
    private val entries = db.entryDao()
    private val checkins = db.moodCheckinDao()
    private val dayMoods = db.dayMoodDao()

    fun entriesFor(date: LocalDate): Flow<List<EntryEntity>> = entries.forDate(date)

    fun checkinsFor(date: LocalDate): Flow<List<MoodCheckinEntity>> = checkins.forDate(date)

    fun allEntries(): Flow<List<EntryEntity>> = entries.all()

    /**
     * Entries containing every part of [q] (see [SearchText.parseQuery]: words, and "quoted phrases") anywhere,
     * in any order, ignoring case and accents, newest first, each with the level of its check-in. A query with
     * no parts matches nothing. User text only ever goes into bound arguments, never into the SQL.
     */
    fun search(q: String): Flow<List<SearchResult>> {
        val parts = SearchText.parseQuery(q)
        if (parts.isEmpty()) return flowOf(emptyList())
        val where = parts.joinToString(" AND ") { "searchText LIKE ? ESCAPE '\\'" }
        val sql =
            "SELECT entries.*, (SELECT level FROM mood_checkins WHERE entryId = entries.id) AS level " +
                "FROM entries WHERE $where ORDER BY date DESC, time DESC, id DESC"
        val args = parts.map { "%" + it.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        return entries
            .search(SimpleSQLiteQuery(sql, args.toTypedArray()))
            // Whatever the query, searching never crashes the app: an SQLite error is "no results".
            .catch { error -> if (error is SQLiteException) emit(emptyList()) else throw error }
    }

    /** The only place `searchText` is set: every write of an entry goes through here. */
    private fun EntryEntity.indexed(): EntryEntity = copy(searchText = SearchText.normalize(text))

    suspend fun addEntry(
        date: LocalDate,
        time: LocalTime,
        text: String,
        checkinId: Long? = null,
    ): Long =
        db.withTransaction {
            val now = Instant.now()
            val entry = EntryEntity(date = date, time = time, text = text, createdAt = now, updatedAt = now)
            val id = entries.insert(entry.indexed())
            if (checkinId != null) linkInTransaction(id, checkinId)
            id
        }

    suspend fun getEntry(id: Long): EntryEntity? = entries.get(id)

    suspend fun getCheckin(id: Long): MoodCheckinEntity? = checkins.get(id)

    suspend fun checkinForEntry(entryId: Long): MoodCheckinEntity? = checkins.forEntry(entryId)

    /**
     * Saves [entry]'s edits, stamping `updatedAt` and keeping the stored `createdAt`. If its date changed, its
     * linked check-in moves to the new date (time unchanged), in the same transaction. Throws if it is gone.
     */
    suspend fun updateEntry(entry: EntryEntity) =
        db.withTransaction {
            val existing = entries.get(entry.id) ?: throw NoSuchElementException("No entry ${entry.id}")
            updateInTransaction(existing, entry.copy(createdAt = existing.createdAt, updatedAt = Instant.now()))
        }

    private suspend fun updateInTransaction(
        existing: EntryEntity,
        updated: EntryEntity,
    ) {
        entries.update(updated.indexed())
        if (existing.date != updated.date) {
            checkins.forEntry(existing.id)?.let { moveCheckin(it, updated.date) }
        }
    }

    /** Moves [checkin] to [date], keeping its time unless that would put it in the future; then it is capped at now. */
    private suspend fun moveCheckin(
        checkin: MoodCheckinEntity,
        date: LocalDate,
    ) {
        val now = LocalDateTime.now(clock)
        if (LocalDateTime.of(date, checkin.time).isAfter(now)) {
            checkins.setDateAndTime(checkin.id, now.toLocalDate(), now.toLocalTime())
        } else {
            checkins.setDateAndTime(checkin.id, date, checkin.time)
        }
    }

    /**
     * Saves an entry and its mood row as one transaction: inserts when [entryId] is null, otherwise edits that
     * entry. A failure (a missing check-in, a check-in from another day) rolls everything back.
     * [deleteCheckinId] is a check-in to delete in the same transaction (the mood the editor cleared), before
     * [checkin] is applied; a missing one is ignored.
     */
    suspend fun saveEntry(
        entryId: Long?,
        date: LocalDate,
        time: LocalTime,
        text: String,
        checkin: CheckinChoice,
        deleteCheckinId: Long? = null,
    ): Long =
        db.withTransaction {
            val now = Instant.now()
            if (deleteCheckinId != null) checkins.deleteById(deleteCheckinId)
            if (entryId == null) {
                val entry = EntryEntity(date = date, time = time, text = text, createdAt = now, updatedAt = now)
                val id = entries.insert(entry.indexed())
                applyChoice(id, date, time, checkin)
                id
            } else {
                val existing = entries.get(entryId) ?: throw NoSuchElementException("No entry $entryId")
                applyChoice(entryId, date, time, checkin)
                updateInTransaction(existing, existing.copy(date = date, time = time, text = text, updatedAt = now))
                entryId
            }
        }

    private suspend fun applyChoice(
        entryId: Long,
        date: LocalDate,
        time: LocalTime,
        choice: CheckinChoice,
    ) {
        when (choice) {
            CheckinChoice.None -> checkins.unlinkEntry(entryId)
            is CheckinChoice.Attach -> {
                val target = checkins.get(choice.checkinId) ?: throw NoSuchElementException("No check-in")
                // The entry's own check-in is kept as is; any other must be free and from the entry's day: a
                // check-in is never moved from one entry to another here.
                if (target.entryId != entryId) {
                    require(target.entryId == null) { "Check-in belongs to another entry" }
                    require(target.date == date) { "Check-in is from another day" }
                    linkInTransaction(entryId, target.id)
                }
            }
            is CheckinChoice.New -> {
                require(choice.level in MIN_LEVEL..MAX_LEVEL) { "Level out of range" }
                checkins.unlinkEntry(entryId)
                checkins.insert(MoodCheckinEntity(date = date, time = time, level = choice.level, entryId = entryId))
            }
        }
    }

    suspend fun deleteEntry(entry: EntryEntity) = entries.delete(entry)

    /** Deletes entry [id], keeping its check-in; returns what Undo needs, or null when it is already gone. */
    suspend fun deleteEntryForUndo(id: Long): DeletedEntry? =
        db.withTransaction {
            val entry = entries.get(id) ?: return@withTransaction null
            val deleted = DeletedEntry(entry, checkins.forEntry(id)?.id)
            entries.delete(entry)
            deleted
        }

    /**
     * Puts a deleted entry back with the same ID and timestamps, and re-links its check-in only if that
     * check-in still exists and nobody linked it elsewhere meanwhile. Does nothing if the entry is back already.
     */
    suspend fun restoreEntry(deleted: DeletedEntry) =
        db.withTransaction {
            if (entries.get(deleted.entry.id) != null) return@withTransaction
            entries.insert(deleted.entry.indexed())
            val checkin = deleted.checkinId?.let { checkins.get(it) }
            if (checkin != null && checkin.entryId == null) checkins.setEntry(checkin.id, deleted.entry.id)
        }

    /** Deletes check-in [id]; returns the row for [restoreCheckin], or null when it is already gone. */
    suspend fun deleteCheckinForUndo(id: Long): MoodCheckinEntity? =
        db.withTransaction {
            val checkin = checkins.get(id) ?: return@withTransaction null
            checkins.delete(checkin)
            checkin
        }

    /** Puts a deleted check-in back with its ID, linked only if its entry exists and has no other check-in. */
    suspend fun restoreCheckin(checkin: MoodCheckinEntity) =
        db.withTransaction {
            if (checkins.get(checkin.id) != null) return@withTransaction
            val entryId = checkin.entryId
            val linkable = entryId != null && entries.get(entryId) != null && checkins.forEntry(entryId) == null
            checkins.insert(checkin.copy(entryId = if (linkable) entryId else null))
        }

    suspend fun addCheckin(
        date: LocalDate,
        time: LocalTime,
        level: Int,
        entryId: Long? = null,
    ): Long =
        db.withTransaction {
            val id = checkins.insert(MoodCheckinEntity(date = date, time = time, level = level))
            if (entryId != null) linkInTransaction(entryId, id)
            id
        }

    suspend fun deleteCheckin(checkin: MoodCheckinEntity) = checkins.delete(checkin)

    /** Deletes the check-in with [id]; does nothing if it is already gone. */
    suspend fun deleteCheckinById(id: Long) = checkins.deleteById(id)

    suspend fun setDayMood(
        date: LocalDate,
        level: Int,
    ) = dayMoods.upsert(DayMoodEntity(date, level))

    suspend fun clearDayMood(date: LocalDate) = dayMoods.delete(date)

    /** Links [checkinId] to [entryId] one-to-one; a null [checkinId] unlinks the entry's check-in. */
    suspend fun link(
        entryId: Long,
        checkinId: Long?,
    ) = db.withTransaction {
        if (checkinId == null) checkins.unlinkEntry(entryId) else linkInTransaction(entryId, checkinId)
    }

    private suspend fun linkInTransaction(
        entryId: Long,
        checkinId: Long,
    ) {
        // A missing check-in throws here, before anything is changed; a missing entry fails the foreign key
        // below. Either way the surrounding transaction rolls back and the existing link survives.
        checkins.get(checkinId) ?: throw NoSuchElementException("No check-in $checkinId")
        // Clear the entry's current check-in first (unique index backstop); moving the check-in
        // from another entry happens implicitly because it has a single entryId column.
        checkins.unlinkEntry(entryId)
        checkins.setEntry(checkinId, entryId)
    }

    suspend fun entryCount(): Int = entries.count()

    suspend fun checkinCount(): Int = checkins.count()

    fun entriesBetween(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<EntryEntity>> = entries.between(start, end)

    fun checkinsBetween(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<MoodCheckinEntity>> = checkins.between(start, end)

    fun dayMood(date: LocalDate): Flow<DayMoodEntity?> = dayMoods.forDate(date)

    /** The day moods the user set from [start] to [end], both included, oldest first. */
    fun dayMoodsBetween(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<DayMoodEntity>> = dayMoods.between(start, end)

    suspend fun isEmpty(): Boolean = entryCount() == 0 && checkinCount() == 0

    suspend fun findEntry(
        date: LocalDate,
        time: LocalTime,
        text: String,
    ): EntryEntity? = entries.find(date, time, text)

    suspend fun findCheckin(
        date: LocalDate,
        time: LocalTime,
        level: Int,
    ): MoodCheckinEntity? = checkins.find(date, time, level)

    /** Every entry, check-in and day mood as stored, oldest first, for the JSON export. */
    suspend fun allEntriesOnce(): List<EntryEntity> = entries.allOnce()

    suspend fun allCheckinsOnce(): List<MoodCheckinEntity> = checkins.allOnce()

    suspend fun allDayMoodsOnce(): List<DayMoodEntity> = dayMoods.allOnce()

    suspend fun getDayMood(date: LocalDate): DayMoodEntity? = dayMoods.get(date)

    /** Inserts [entry] for a JSON import as it is (timestamps kept, a new ID), with its search text computed. */
    suspend fun insertImportedEntry(entry: EntryEntity): Long = entries.insert(entry.copy(id = 0).indexed())

    /** Inserts [checkin] for a JSON import, unlinked and with a new ID; link it with [link]. */
    suspend fun insertImportedCheckin(checkin: MoodCheckinEntity): Long =
        checkins.insert(checkin.copy(id = 0, entryId = null))

    suspend fun <T> inTransaction(block: suspend () -> T): T = db.withTransaction { block() }
}
