package com.dayline.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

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

    // LIKE is case-insensitive for ASCII only. The caller escapes %, _ and \ in the pattern.
    @Query("SELECT * FROM entries WHERE text LIKE :pattern ESCAPE '\\' ORDER BY date DESC, time DESC, id DESC")
    fun search(pattern: String): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE date BETWEEN :start AND :end ORDER BY date ASC, time ASC, id ASC")
    fun between(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun get(id: Long): EntryEntity?

    @Query("SELECT COUNT(*) FROM entries")
    suspend fun count(): Int

    @Query("SELECT * FROM entries WHERE date = :date AND time = :time AND text = :text LIMIT 1")
    suspend fun find(
        date: LocalDate,
        time: LocalTime,
        text: String,
    ): EntryEntity?
}
