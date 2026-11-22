package com.dayline.app.data.db

import androidx.room.Entity
import java.time.LocalDate

/** A manual override of a day's mood level (1..5). No row means the day mood is automatic. */
@Entity(tableName = "day_moods", primaryKeys = ["date"])
data class DayMoodEntity(
    val date: LocalDate,
    val level: Int,
)
