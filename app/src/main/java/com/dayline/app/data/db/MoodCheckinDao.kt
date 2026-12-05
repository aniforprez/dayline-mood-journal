package com.dayline.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

@Suppress("TooManyFunctions") // One DAO per table; each function is one query.
@Dao
interface MoodCheckinDao {
    @Insert
    suspend fun insert(checkin: MoodCheckinEntity): Long

    @Delete
    suspend fun delete(checkin: MoodCheckinEntity)

    @Query("DELETE FROM mood_checkins WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM mood_checkins WHERE date = :date ORDER BY time ASC, id ASC")
    fun forDate(date: LocalDate): Flow<List<MoodCheckinEntity>>

    @Query("SELECT * FROM mood_checkins WHERE date BETWEEN :start AND :end ORDER BY date ASC, time ASC, id ASC")
    fun between(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<MoodCheckinEntity>>

    @Query("UPDATE mood_checkins SET entryId = NULL WHERE entryId = :entryId")
    suspend fun unlinkEntry(entryId: Long)

    @Query("UPDATE mood_checkins SET entryId = :entryId WHERE id = :checkinId")
    suspend fun setEntry(
        checkinId: Long,
        entryId: Long?,
    )

    @Query("SELECT * FROM mood_checkins WHERE id = :id")
    suspend fun get(id: Long): MoodCheckinEntity?

    @Query("SELECT * FROM mood_checkins WHERE entryId = :entryId")
    suspend fun forEntry(entryId: Long): MoodCheckinEntity?

    @Query("UPDATE mood_checkins SET date = :date, time = :time WHERE id = :id")
    suspend fun setDateAndTime(
        id: Long,
        date: LocalDate,
        time: LocalTime,
    )

    @Query("SELECT * FROM mood_checkins ORDER BY date ASC, time ASC, id ASC")
    suspend fun allOnce(): List<MoodCheckinEntity>

    @Query("SELECT COUNT(*) FROM mood_checkins")
    suspend fun count(): Int

    @Query("SELECT * FROM mood_checkins WHERE date = :date AND time = :time AND level = :level LIMIT 1")
    suspend fun find(
        date: LocalDate,
        time: LocalTime,
        level: Int,
    ): MoodCheckinEntity?
}
