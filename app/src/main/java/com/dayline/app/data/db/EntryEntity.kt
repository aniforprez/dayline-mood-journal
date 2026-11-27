package com.dayline.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "entries")
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val time: LocalTime,
    val text: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    /**
     * Derived from [text] by `SearchText.normalize`, only ever computed by `JournalRepository` on every write;
     * whatever a caller puts here is replaced. It is not user data: never export it (JSON export) and never
     * read it from an import. Import must go through the repository so it is recomputed.
     */
    @ColumnInfo(defaultValue = "''") val searchText: String = "",
)
