package com.dayline.app.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class RoundTripTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var otherDb: AppDatabase
    private lateinit var other: JournalRepository

    private val day1 = LocalDate.of(2026, 11, 20)
    private val day2 = LocalDate.of(2026, 11, 21)
    private val nine = LocalTime.of(9, 0)
    private val ten = LocalTime.of(10, 30)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        otherDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        other = JournalRepository(otherDb)
    }

    @After
    fun tearDown() {
        db.close()
        otherDb.close()
    }

    /** Entries "a" (linked to a level 4 check-in) and "b" on [day1], "c" on [day2]; an unlinked level 2; a day mood. */
    private suspend fun seed(into: JournalRepository) {
        val a = into.addEntry(day1, nine, "a")
        into.addEntry(day1, ten, "b")
        into.addEntry(day2, nine, "c\nwith a second line")
        into.addCheckin(day1, nine, 4, entryId = a)
        into.addCheckin(day2, ten, 2)
        into.setDayMood(day1, 5)
    }

    private suspend fun exportAndParse(from: JournalRepository): Backup =
        JsonImporter.parse(JournalExporter.export(from))

    private suspend fun JournalRepository.levelOfEntry(
        date: LocalDate,
        time: LocalTime,
        text: String,
    ): Int? = findEntry(date, time, text)?.let { checkinForEntry(it.id)?.level }

    @Test
    fun roundTripKeepsEntriesCheckinsTheLinkAndTheDayMood() =
        runTest {
            seed(repo)
            val result = JsonImporter.import(other, exportAndParse(repo))

            assertEquals(ImportResult(entries = 3, checkins = 2, dayMoods = 1, duplicates = 0, skipped = 0), result)
            assertEquals(4, other.levelOfEntry(day1, nine, "a"))
            assertNull(other.levelOfEntry(day1, ten, "b"))
            assertNotNull(other.findEntry(day2, nine, "c\nwith a second line"))
            assertNotNull(other.findCheckin(day2, ten, 2))
            assertNull(other.findCheckin(day2, ten, 2)?.entryId)
            assertEquals(5, other.dayMood(day1).first()?.level)
            val original = repo.findEntry(day1, nine, "a")!!
            val copy = other.findEntry(day1, nine, "a")!!
            assertEquals(original.createdAt, copy.createdAt)
            assertEquals(original.updatedAt, copy.updatedAt)
            // The search index is derived, so it works on imported entries without being in the file.
            assertEquals(1, other.search("second").first().size)
        }

    @Test
    fun theFileHasTheContractFieldsAndNoSearchText() =
        runTest {
            seed(repo)
            val json = JournalExporter.export(repo)
            assertTrue(json.contains("\"version\":1"))
            assertFalse(json.contains("searchText"))
            val backup = JsonImporter.parse(json)
            assertEquals(1, backup.version)
            assertEquals("2026-11-20", backup.entries.first().date)
            assertEquals("09:00:00", backup.entries.first().time)
            assertEquals(5, backup.dayMoods.single().level)
        }

    @Test
    fun mergeKeepsExistingRowsAndAddsOnlyTheNewOnes() =
        runTest {
            seed(repo)
            val backup = exportAndParse(repo)
            // The target already holds "a" with its check-in, and an entry the file does not have.
            val existingA = other.addEntry(day1, nine, "a")
            other.addCheckin(day1, nine, 4, entryId = existingA)
            other.addEntry(day1, LocalTime.of(23, 0), "only here")
            val before = other.findEntry(day1, nine, "a")!!

            val result = JsonImporter.import(other, backup)

            // Entry "a" and its level-4 check-in are the duplicates; the rest is new.
            assertEquals(ImportResult(entries = 2, checkins = 1, dayMoods = 1, duplicates = 2, skipped = 0), result)
            assertEquals(before, other.findEntry(day1, nine, "a"))
            assertEquals(4, other.levelOfEntry(day1, nine, "a"))
            assertNotNull(other.findEntry(day1, LocalTime.of(23, 0), "only here"))
            assertNotNull(other.findEntry(day1, ten, "b"))
            assertEquals(4, other.entryCount())
            assertEquals(2, other.checkinCount())
        }

    @Test
    fun importingTheSameFileTwiceAddsNothingTheSecondTime() =
        runTest {
            seed(repo)
            val backup = exportAndParse(repo)
            JsonImporter.import(other, backup)
            val afterFirst = JournalExporter.backup(other)

            val second = JsonImporter.import(other, backup)

            assertEquals(ImportResult(entries = 0, checkins = 0, dayMoods = 0, duplicates = 6, skipped = 0), second)
            assertEquals(afterFirst, JournalExporter.backup(other))
        }

    @Test
    fun aFileDayMoodNeverReplacesTheOneThatIsThere() =
        runTest {
            seed(repo)
            other.setDayMood(day1, 2)

            val result = JsonImporter.import(other, exportAndParse(repo))

            assertEquals(0, result.dayMoods)
            assertEquals(1, result.duplicates)
            assertEquals(2, other.dayMood(day1).first()?.level)
        }

    @Test
    fun aFileLinkOntoAnEntryThatAlreadyHasACheckinIsDropped() =
        runTest {
            seed(repo)
            val existing = other.addEntry(day1, nine, "a")
            val theirs = other.addCheckin(day1, nine, 3, entryId = existing)

            val result = JsonImporter.import(other, exportAndParse(repo))

            assertEquals(2, result.checkins) // The level-4 check-in is new (the level differs), and so is level 2.
            assertEquals(theirs, other.checkinForEntry(existing)?.id)
            assertNull(other.findCheckin(day1, nine, 4)?.entryId)
        }

    @Test
    fun aFileLinkOntoACheckinThatIsAlreadyLinkedElsewhereIsDropped() =
        runTest {
            seed(repo)
            // The target has the level-4 check-in, but linked to a different entry; "a" is not there.
            val elsewhere = other.addEntry(day2, ten, "elsewhere")
            val checkin = other.addCheckin(day1, nine, 4, entryId = elsewhere)

            val result = JsonImporter.import(other, exportAndParse(repo))

            assertEquals(3, result.entries)
            assertEquals(1, result.checkins)
            assertEquals(elsewhere, other.getCheckin(checkin)?.entryId)
            assertNull(other.levelOfEntry(day1, nine, "a"))
        }

    @Test
    fun malformedJsonThrowsATypedException() {
        listOf("not json at all", "", "[]", "{}", """{"version":"one","entries":[]}""", """{"version":1,"entries":3}""")
            .forEach { text ->
                assertThrows(text, BackupException.NotABackup::class.java) { JsonImporter.parse(text) }
            }
    }

    @Test
    fun aNewerVersionIsRefusedAndNothingIsWritten() =
        runTest {
            seed(repo)
            val newer = """{"version":2,"entries":[{"id":1,"date":"2026-11-20","time":"09:00","text":"x"}]}"""
            val error = assertThrows(BackupException.NewerVersion::class.java) { JsonImporter.parse(newer) }
            assertEquals(2, error.version)
            assertEquals(0, other.entryCount())
        }

    @Test
    fun oddRowsAreSkippedAndCountedAndTheRestImports() =
        runTest {
            val json =
                """
                {"version":1,
                 "entries":[
                   {"id":1,"date":"2026-11-20","time":"09:00:00","text":"fine"},
                   {"id":2,"date":"2026-11-20","time":"10:00:00"},
                   {"id":3,"date":"2026-11-21","time":"09:00:00","text":"also fine"},
                   {"id":4,"date":"garbage","time":"09:00:00","text":"bad date"}],
                 "checkins":[
                   {"id":10,"date":"2026-11-20","time":"09:00:00","level":0},
                   {"id":11,"date":"2026-11-20","time":"09:30:00","level":7},
                   {"id":12,"date":"2026-11-20","time":"11:00:00","level":3,"entryId":99},
                   {"id":13,"date":"2026-11-20","time":"09:00:00","level":4,"entryId":1}],
                 "dayMoods":[{"date":"2026-11-20","level":9},{"date":"2026-11-21","level":1}]}
                """.trimIndent()

            val result = JsonImporter.import(other, JsonImporter.parse(json))

            assertEquals(ImportResult(entries = 2, checkins = 2, dayMoods = 1, duplicates = 0, skipped = 5), result)
            assertEquals(4, other.levelOfEntry(day1, nine, "fine"))
            // The check-in whose entry is not in the file is kept, unlinked.
            assertNull(other.findCheckin(day1, LocalTime.of(11, 0), 3)?.entryId)
            assertNotNull(other.findCheckin(day1, LocalTime.of(11, 0), 3))
            assertNull(other.findEntry(day1, ten, "bad date"))
        }

    @Test
    fun aFailureMidImportLeavesTheDatabaseAsItWas() =
        runTest {
            seed(repo)
            other.addEntry(day2, nine, "mine")
            val before = JournalExporter.backup(other)

            val backup = exportAndParse(repo)

            val failure = runCatching { JsonImporter.merge(other, backup, dryRun = false) { error("forced") } }

            assertTrue(failure.exceptionOrNull() is IllegalStateException)

            assertEquals(before, JournalExporter.backup(other))
        }

    @Test
    fun theDryRunCountsWhatTheImportWritesAndWritesNothing() =
        runTest {
            seed(repo)
            val backup = exportAndParse(repo)
            val existingA = other.addEntry(day1, nine, "a")
            other.addCheckin(day1, nine, 4, entryId = existingA)
            other.setDayMood(day1, 1)
            val before = JournalExporter.backup(other)

            val preview = JsonImporter.preview(other, backup)

            assertEquals(before, JournalExporter.backup(other))
            val real = JsonImporter.import(other, backup)
            assertEquals(real, preview)
            assertEquals(ImportResult(entries = 2, checkins = 1, dayMoods = 0, duplicates = 3, skipped = 0), real)
        }

    @Test
    fun theSharedFixtureParsesAndImports() =
        runTest {
            val json = checkNotNull(javaClass.classLoader?.getResource("backup-v1-sample.json")).readText()
            val backup = JsonImporter.parse(json)
            assertEquals(2, backup.entries.size)

            val result = JsonImporter.import(other, backup)

            assertEquals(ImportResult(entries = 2, checkins = 2, dayMoods = 1, duplicates = 0, skipped = 0), result)
            val linked = other.findEntry(day1, LocalTime.of(9, 30), "Slow start, then a long walk by the river.")
            assertEquals(4, other.checkinForEntry(checkNotNull(linked).id)?.level)
            assertEquals(5, other.dayMood(day1).first()?.level)
            assertNotNull(other.findEntry(day2, LocalTime.of(21, 5), "Cooked for friends.\nLate night."))
        }
}
