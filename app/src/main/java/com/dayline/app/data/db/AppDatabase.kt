package com.dayline.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [EntryEntity::class, MoodCheckinEntity::class, DayMoodEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao

    abstract fun moodCheckinDao(): MoodCheckinDao

    abstract fun dayMoodDao(): DayMoodDao
}
