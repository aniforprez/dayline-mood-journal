package com.dayline.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface DayMoodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(dayMood: DayMoodEntity)

    @Query("DELETE FROM day_moods WHERE date = :date")
    suspend fun delete(date: LocalDate)

    @Query("SELECT * FROM day_moods WHERE date = :date")
    fun forDate(date: LocalDate): Flow<DayMoodEntity?>

    @Query("SELECT * FROM day_moods WHERE date = :date")
    suspend fun get(date: LocalDate): DayMoodEntity?

    @Query("SELECT * FROM day_moods ORDER BY date ASC")
    suspend fun allOnce(): List<DayMoodEntity>

    @Query("SELECT * FROM day_moods WHERE date BETWEEN :start AND :end ORDER BY date ASC")
    fun between(
        start: LocalDate,
        end: LocalDate,
    ): Flow<List<DayMoodEntity>>
}
