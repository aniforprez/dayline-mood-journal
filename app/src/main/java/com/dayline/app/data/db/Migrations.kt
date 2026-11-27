package com.dayline.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dayline.app.data.SearchText

private const val BACKFILL_PAGE_SIZE = 500

/** Adds `entries.searchText` and fills it for the entries that exist, a page of rows at a time. */
val MIGRATION_1_2: Migration =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `entries` ADD COLUMN `searchText` TEXT NOT NULL DEFAULT ''")
            var lastId = Long.MIN_VALUE
            while (true) {
                val page =
                    db
                        .query(
                            "SELECT `id`, `text` FROM `entries` WHERE `id` > ? ORDER BY `id` LIMIT $BACKFILL_PAGE_SIZE",
                            arrayOf<Any>(lastId),
                        ).use { cursor ->
                            buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
                        }
                if (page.isEmpty()) break
                page.forEach { (id, text) ->
                    db.execSQL(
                        "UPDATE `entries` SET `searchText` = ? WHERE `id` = ?",
                        arrayOf<Any>(SearchText.normalize(text), id),
                    )
                }
                lastId = page.last().first
            }
        }
    }

/** The database builder the app uses; `name` is the file. Every migration must be listed here. */
fun appDatabaseBuilder(
    context: Context,
    name: String,
): RoomDatabase.Builder<AppDatabase> =
    Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2)
