package com.dayline.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

@Suppress("TooManyFunctions") // One DAO per table; each function is one query.
@Dao
interface EntryDao {
    @Insert
    suspend fun insert(entry: EntryEntity): Long

    @Update
    suspend fun update(entry: EntryEntity)

    @Delete
    suspend fun delete(entry: EntryEntity)

    @Query("SELECT * FROM entries WHERE date = :date ORDER BY time ASC, id ASC")
    fun forDate(date: LocalDate): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries ORDER BY date DESC, time DESC, id DESC")
    fun all(): Flow<List<EntryEntity>>

    /**
     * Runs a query built by `JournalRepository.search` (a variable number of LIKE clauses, all values bound as
     * arguments); it re-runs when entries or check-ins change.
     */
    @RawQuery(observedEntities = [EntryEntity::class, MoodCheckinEntity::class])
    fun search(query: SupportSQLiteQuery): Flow<List<SearchResult>>

    @Query("SELECT * FROM entries WHERE date BETWEEN :start AND :end ORDER BY date ASC, time ASC, id ASC")
    fun between(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun get(id: Long): EntryEntity?

    @Query("SELECT * FROM entries ORDER BY date ASC, time ASC, id ASC")
    suspend fun allOnce(): List<EntryEntity>

    @Query("SELECT COUNT(*) FROM entries")
    suspend fun count(): Int

    @Query("SELECT * FROM entries WHERE date = :date AND time = :time AND text = :text LIMIT 1")
    suspend fun find(
        date: LocalDate,
        time: LocalTime,
        text: String,
    ): EntryEntity?
}
