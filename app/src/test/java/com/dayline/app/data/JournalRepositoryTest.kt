package com.dayline.app.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class JournalRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val day = LocalDate.of(2026, 11, 22)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    private suspend fun onlyCheckin() = repo.checkinsFor(day).first().single()

    private suspend fun onlyEntryText(): String {
        val entries = repo.entriesFor(day).first()
        return entries.single().text
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndReadEntry() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "hello")
            val entries = repo.entriesFor(day).first()
            assertEquals(1, entries.size)
            assertEquals(id, entries[0].id)
            assertEquals("hello", entries[0].text)
            assertEquals(LocalTime.of(9, 0), entries[0].time)
        }

    @Test
    fun entriesForReturnsOnlyThatDateOrderedByTime() =
        runTest {
            repo.addEntry(day, LocalTime.of(15, 0), "late")
            repo.addEntry(day, LocalTime.of(8, 0), "early")
            repo.addEntry(day.plusDays(1), LocalTime.of(7, 0), "other day")
            assertEquals(listOf("early", "late"), repo.entriesFor(day).first().map { it.text })
        }

    @Test
    fun searchIsCaseInsensitiveNewestFirst() =
        runTest {
            // SQLite LIKE folds ASCII case only; non-ASCII case-folding is out of scope.
            repo.addEntry(day, LocalTime.of(9, 0), "Went to MOVE class")
            repo.addEntry(day.plusDays(1), LocalTime.of(8, 0), "remove the tile")
            repo.addEntry(day, LocalTime.of(10, 0), "unrelated")
            val results = repo.search("move").first().map { it.text }
            assertEquals(listOf("remove the tile", "Went to MOVE class"), results)
        }

    @Test
    fun searchBlankReturnsEmpty() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "anything")
            assertTrue(repo.search("").first().isEmpty())
            assertTrue(repo.search("   ").first().isEmpty())
        }

    @Test
    fun searchTreatsPercentLiterally() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "100% done")
            repo.addEntry(day, LocalTime.of(10, 0), "nothing")
            assertEquals(listOf("100% done"), repo.search("%").first().map { it.text })
        }

    @Test
    fun linkSetsLink() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val checkinId = repo.addCheckin(day, LocalTime.of(9, 0), 4)
            repo.link(entryId, checkinId)
            assertEquals(entryId, onlyCheckin().entryId)
        }

    @Test
    fun relinkingUnlinksPreviousCheckin() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val a = repo.addCheckin(day, LocalTime.of(9, 0), 4)
            val b = repo.addCheckin(day, LocalTime.of(9, 5), 2)
            repo.link(entryId, a)
            repo.link(entryId, b)
            val byId = repo.checkinsFor(day).first().associateBy { it.id }
            assertNull(byId.getValue(a).entryId)
            assertEquals(entryId, byId.getValue(b).entryId)
        }

    @Test
    fun movingCheckinToAnotherEntryLeavesFirstEntryUnlinked() =
        runTest {
            val e1 = repo.addEntry(day, LocalTime.of(9, 0), "one")
            val e2 = repo.addEntry(day, LocalTime.of(10, 0), "two")
            val a = repo.addCheckin(day, LocalTime.of(9, 0), 4)
            repo.link(e1, a)
            repo.link(e2, a)
            assertEquals(e2, onlyCheckin().entryId)
        }

    @Test
    fun linkNullUnlinksEntry() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val a = repo.addCheckin(day, LocalTime.of(9, 0), 4, entryId)
            assertEquals(entryId, onlyCheckin().entryId)
            repo.link(entryId, null)
            assertNull(onlyCheckin().entryId)
            assertEquals(a, onlyCheckin().id)
        }

    @Test
    fun addEntryWithCheckinIdLinksOneToOne() =
        runTest {
            val first = repo.addEntry(day, LocalTime.of(9, 0), "one")
            val c = repo.addCheckin(day, LocalTime.of(9, 0), 3, first)
            val second = repo.addEntry(day, LocalTime.of(10, 0), "two", c)
            val checkin = repo.checkinsFor(day).first().single()
            assertEquals(second, checkin.entryId)
        }

    @Test
    fun addCheckinWithEntryIdReplacesExistingCheckin() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val a = repo.addCheckin(day, LocalTime.of(9, 0), 3, entryId)
            val b = repo.addCheckin(day, LocalTime.of(9, 5), 5, entryId)
            val byId = repo.checkinsFor(day).first().associateBy { it.id }
            assertNull(byId.getValue(a).entryId)
            assertEquals(entryId, byId.getValue(b).entryId)
        }

    @Test
    fun deletingEntryKeepsCheckinWithNullLink() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            repo.addCheckin(day, LocalTime.of(9, 0), 4, entryId)
            repo.deleteEntry(repo.entriesFor(day).first().single())
            val checkin = repo.checkinsFor(day).first().single()
            assertNull(checkin.entryId)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun dayBoundaryEntriesLandOnTheRightDates() =
        runTest {
            repo.addEntry(day, LocalTime.of(23, 59), "before midnight")
            repo.addEntry(day.plusDays(1), LocalTime.of(0, 1), "after midnight")
            assertEquals(listOf("before midnight"), repo.entriesFor(day).first().map { it.text })
            assertEquals(listOf("after midnight"), repo.entriesFor(day.plusDays(1)).first().map { it.text })
        }

    @Test
    fun betweenIsInclusiveOfBothEnds() =
        runTest {
            for (offset in 0L..3L) {
                repo.addEntry(day.plusDays(offset), LocalTime.of(9, 0), "e$offset")
                repo.addCheckin(day.plusDays(offset), LocalTime.of(9, 0), 3)
            }
            val entries = repo.entriesBetween(day.plusDays(1), day.plusDays(2)).first()
            assertEquals(listOf("e1", "e2"), entries.map { it.text }.sorted())
            assertEquals(2, repo.checkinsBetween(day.plusDays(1), day.plusDays(2)).first().size)
        }

    @Test
    fun setAndClearDayMood() =
        runTest {
            repo.setDayMood(day, 4)
            assertEquals(4, repo.dayMood(day).first()?.level)
            repo.setDayMood(day, 2)
            assertEquals(2, repo.dayMood(day).first()?.level)
            repo.clearDayMood(day)
            assertNull(repo.dayMood(day).first())
        }

    @Test
    fun dayMoodsBetweenIsInclusiveOfBothEndsAndOrderedByDate() =
        runTest {
            for (offset in 3L downTo 0L) repo.setDayMood(day.plusDays(offset), offset.toInt() + 1)
            val moods = repo.dayMoodsBetween(day.plusDays(1), day.plusDays(2)).first()
            assertEquals(listOf(day.plusDays(1), day.plusDays(2)), moods.map { it.date })
            assertEquals(listOf(2, 3), moods.map { it.level })
            assertTrue(repo.dayMoodsBetween(day.plusDays(10), day.plusDays(11)).first().isEmpty())
        }

    @Test
    fun dayMoodsBetweenUpdatesWhenAMoodChanges() =
        runTest {
            val moods = repo.dayMoodsBetween(day, day.plusDays(1))
            assertTrue(moods.first().isEmpty())
            repo.setDayMood(day, 4)
            assertEquals(listOf(4), moods.first().map { it.level })
            repo.clearDayMood(day)
            assertTrue(moods.first().isEmpty())
        }

    @Test
    fun countsAndEmptiness() =
        runTest {
            assertTrue(repo.isEmpty())
            repo.addEntry(day, LocalTime.of(9, 0), "a")
            repo.addEntry(day, LocalTime.of(10, 0), "b")
            repo.addCheckin(day, LocalTime.of(9, 0), 3)
            assertEquals(2, repo.entryCount())
            assertEquals(1, repo.checkinCount())
            assertEquals(false, repo.isEmpty())
        }

    @Test
    fun findEntryAndCheckinMatchExactly() =
        runTest {
            val id = repo.addEntry(day, LocalTime.of(9, 0), "a")
            val cid = repo.addCheckin(day, LocalTime.of(9, 0), 3)
            assertEquals(id, repo.findEntry(day, LocalTime.of(9, 0), "a")?.id)
            assertNull(repo.findEntry(day, LocalTime.of(9, 0), "b"))
            assertEquals(cid, repo.findCheckin(day, LocalTime.of(9, 0), 3)?.id)
            assertNull(repo.findCheckin(day, LocalTime.of(9, 0), 4))
        }

    @Test
    fun updateEntryPersistsChanges() =
        runTest {
            repo.addEntry(day, LocalTime.of(9, 0), "old")
            val entry = repo.entriesFor(day).first().single()
            repo.updateEntry(entry.copy(text = "new"))
            assertEquals("new", onlyEntryText())
        }

    @Test
    fun deleteCheckinRemovesIt() =
        runTest {
            repo.addCheckin(day, LocalTime.of(9, 0), 3)
            repo.deleteCheckin(repo.checkinsFor(day).first().single())
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun deleteCheckinByIdRemovesOnlyThatCheckinAndIgnoresMissingIds() =
        runTest {
            val first = repo.addCheckin(day, LocalTime.of(9, 0), 3)
            val second = repo.addCheckin(day, LocalTime.of(9, 5), 4)
            repo.deleteCheckinById(first)
            assertEquals(listOf(second), repo.checkinsFor(day).first().map { it.id })
            repo.deleteCheckinById(first)
            repo.deleteCheckinById(9_999)
            assertEquals(listOf(second), repo.checkinsFor(day).first().map { it.id })
        }

    @Test(expected = SQLiteConstraintException::class)
    fun uniqueIndexRejectsTwoCheckinsForOneEntry() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val dao = db.moodCheckinDao()
            dao.insert(MoodCheckinEntity(date = day, time = LocalTime.of(9, 0), level = 3, entryId = entryId))
            dao.insert(MoodCheckinEntity(date = day, time = LocalTime.of(9, 5), level = 4, entryId = entryId))
        }

    @Test
    fun failedLinkRollsBackEarlierUnlink() =
        runTest {
            val entryId = repo.addEntry(day, LocalTime.of(9, 0), "e")
            val a = repo.addCheckin(day, LocalTime.of(9, 0), 4, entryId)
            val result = runCatching { repo.link(9999, a) }
            assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
            assertEquals(entryId, onlyCheckin().entryId)
        }

    @Test
    fun addCheckinWithMissingEntryRollsBack() =
        runTest {
            val result = runCatching { repo.addCheckin(day, LocalTime.of(9, 0), 3, 9999) }
            assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun inTransactionRollsBackOnFailure() =
        runTest {
            runCatching {
                repo.inTransaction {
                    repo.addEntry(day, LocalTime.of(9, 0), "a")
                    error("boom")
                }
            }
            assertEquals(0, repo.entryCount())
        }
}
