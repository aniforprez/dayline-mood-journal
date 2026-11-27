package com.dayline.app.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.data.JournalRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class MigrationTest {
    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val dbName = "migration-test.db"
    private val day = LocalDate.of(2026, 11, 20)

    private fun insertV1Entry(
        db: SupportSQLiteDatabase,
        id: Long,
        text: String,
        epochDay: Long = day.toEpochDay(),
    ) {
        db.execSQL(
            "INSERT INTO entries (id, date, time, text, createdAt, updatedAt) VALUES (?, ?, ?, ?, 0, 0)",
            arrayOf<Any>(id, epochDay, LocalTime.of(9, 0).toNanoOfDay(), text),
        )
    }

    @Test
    fun migrationFromOneToTwoBackfillsSearchTextAndValidates() {
        helper.createDatabase(dbName, 1).use { v1 ->
            insertV1Entry(v1, 1, "Café au lait with Sam")
            insertV1Entry(v1, 2, "NAÏVE plan", epochDay = day.toEpochDay() + 1)
            insertV1Entry(v1, 3, "plain")
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2)
        migrated.query("SELECT id, searchText FROM entries ORDER BY id").use {
            val rows = buildList { while (it.moveToNext()) add(it.getLong(0) to it.getString(1)) }
            assertEquals(listOf(1L to "cafe au lait with sam", 2L to "naive plan", 3L to "plain"), rows)
        }
        migrated.close()
    }

    @Test
    fun theBackfillCoversMoreThanOnePageAndTheNewNormalization() {
        val count = 1_250 // more than two pages of 500
        helper.createDatabase(dbName, 1).use { v1 ->
            v1.beginTransaction()
            (1..count).forEach { insertV1Entry(v1, it.toLong(), "Straße\n  Nr $it") }
            v1.setTransactionSuccessful()
            v1.endTransaction()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2)
        migrated.query("SELECT COUNT(*) FROM entries WHERE searchText = 'strasse nr ' || id").use {
            it.moveToFirst()
            assertEquals(count, it.getInt(0))
        }
        // The migration only adds a column: every entry's text is exactly as it was.
        migrated.query("SELECT COUNT(*) FROM entries WHERE text = 'Straße' || char(10) || '  Nr ' || id").use {
            it.moveToFirst()
            assertEquals(count, it.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun oldEntriesAreFoundByAccentFreeAndUpperCaseQueriesAfterMigrating() {
        helper.createDatabase(dbName, 1).use { v1 ->
            insertV1Entry(v1, 1, "Café au lait")
            insertV1Entry(v1, 2, "NAÏVE plan", epochDay = day.toEpochDay() + 1)
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // The builder the app itself uses, so a migration missing from it fails here.
        val room = appDatabaseBuilder(context, dbName).build()
        try {
            val repo = JournalRepository(room)
            runBlocking {
                assertEquals(listOf("Café au lait"), repo.search("CAFE").first().map { it.entry.text })
                assertEquals(listOf("NAÏVE plan"), repo.search("naive").first().map { it.entry.text })
                assertEquals(listOf("NAÏVE plan"), repo.search("AÏV").first().map { it.entry.text })
                assertTrue(repo.search("zzz").first().isEmpty())

                // New writes after the migration are searchable too.
                repo.addEntry(day, LocalTime.of(10, 0), "Crème brûlée")
                assertEquals(listOf("Crème brûlée"), repo.search("creme").first().map { it.entry.text })
            }
        } finally {
            room.close()
            context.deleteDatabase(dbName)
        }
    }
}
