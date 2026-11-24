package com.dayline.app.data

import androidx.room.withTransaction
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Callers compute [LocalDate] and [LocalTime] together from one `LocalDateTime.now()` in the system zone. */
@Suppress("TooManyFunctions")
class JournalRepository(
    private val db: AppDatabase,
) {
    private val entries = db.entryDao()
    private val checkins = db.moodCheckinDao()
    private val dayMoods = db.dayMoodDao()

    fun entriesFor(date: LocalDate): Flow<List<EntryEntity>> = entries.forDate(date)

    fun checkinsFor(date: LocalDate): Flow<List<MoodCheckinEntity>> = checkins.forDate(date)

    fun allEntries(): Flow<List<EntryEntity>> = entries.all()

    /** Substring match on entry text, newest first. A blank query matches nothing. */
    fun search(q: String): Flow<List<EntryEntity>> {
        if (q.isBlank()) return flowOf(emptyList())
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return entries.search("%$escaped%")
    }

    suspend fun addEntry(
        date: LocalDate,
        time: LocalTime,
        text: String,
        checkinId: Long? = null,
    ): Long =
        db.withTransaction {
            val now = Instant.now()
            val entry = EntryEntity(date = date, time = time, text = text, createdAt = now, updatedAt = now)
            val id = entries.insert(entry)
            if (checkinId != null) linkInTransaction(id, checkinId)
            id
        }

    suspend fun updateEntry(entry: EntryEntity) = entries.update(entry)

    suspend fun deleteEntry(entry: EntryEntity) = entries.delete(entry)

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

    suspend fun <T> inTransaction(block: suspend () -> T): T = db.withTransaction { block() }
}
