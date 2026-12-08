package com.dayline.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class JournalRepositoryEditingTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val day = LocalDate.of(2026, 11, 22)
    private val other = LocalDate.of(2026, 11, 20)
    private val nine = LocalTime.of(9, 0)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun pinTimestamps(id: Long) {
        val entry = repo.getEntry(id)!!
        val pinned = entry.copy(createdAt = Instant.ofEpochMilli(1_000), updatedAt = Instant.ofEpochMilli(2_000))
        db.entryDao().update(pinned)
    }

    @Test
    fun linkingAMissingCheckinThrowsAndKeepsTheExistingLink() =
        runTest {
            val entry = repo.addEntry(day, nine, "e")
            val own = repo.addCheckin(day, nine, 4, entry)
            val result = runCatching { repo.link(entry, 9_999) }
            assertTrue(result.isFailure)
            assertEquals(entry, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun addEntryWithAMissingCheckinThrowsAndInsertsNothing() =
        runTest {
            val result = runCatching { repo.addEntry(day, nine, "e", checkinId = 9_999) }
            assertTrue(result.isFailure)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun updateEntryStampsUpdatedAtAndKeepsCreatedAt() =
        runTest {
            val id = repo.addEntry(day, nine, "old")
            pinTimestamps(id)
            repo.saveEntry(id, day, nine, "new", CheckinChoice.None)
            val saved = repo.getEntry(id)!!
            assertEquals("new", saved.text)
            assertEquals(Instant.ofEpochMilli(1_000), saved.createdAt)
            assertTrue(saved.updatedAt.isAfter(Instant.ofEpochMilli(2_000)))
        }

    @Test
    fun updateEntryMovesItsLinkedCheckinToTheNewDateKeepingItsTime() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val checkin = repo.addCheckin(day, LocalTime.of(9, 5), 4, id)
            repo.saveEntry(id, other, nine, "e", CheckinChoice.Attach(checkin))
            val moved = repo.getCheckin(checkin)!!
            assertEquals(other, moved.date)
            assertEquals(LocalTime.of(9, 5), moved.time)
            assertEquals(id, moved.entryId)
        }

    private fun repoAt(now: LocalDateTime): JournalRepository {
        val clock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        return JournalRepository(db, clock)
    }

    @Test
    fun movingAnEntryToTodayCapsItsCheckinAtNowWhenKeepingItsTimeWouldBeInTheFuture() =
        runTest {
            val timed = repoAt(day.atTime(10, 0))
            val id = timed.addEntry(other, nine, "e")
            val checkin = timed.addCheckin(other, LocalTime.of(15, 0), 4, id)
            timed.saveEntry(id, day, nine, "e", CheckinChoice.Attach(checkin))
            val moved = timed.getCheckin(checkin)!!
            assertEquals(day, moved.date)
            assertEquals(LocalTime.of(10, 0), moved.time)
        }

    @Test
    fun movingAnEntryToTodayKeepsItsCheckinTimeWhenItIsNotInTheFuture() =
        runTest {
            val timed = repoAt(day.atTime(10, 0))
            val id = timed.addEntry(other, nine, "e")
            val checkin = timed.addCheckin(other, LocalTime.of(9, 5), 4, id)
            timed.saveEntry(id, day, nine, "e", CheckinChoice.Attach(checkin))
            val moved = timed.getCheckin(checkin)!!
            assertEquals(day, moved.date)
            assertEquals(LocalTime.of(9, 5), moved.time)
        }

    @Test
    fun updateEntryOfAMissingEntryThrows() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            repo.deleteEntryForUndo(id)
            assertTrue(runCatching { repo.saveEntry(id, day, nine, "e", CheckinChoice.None) }.isFailure)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun savingANewEntryWithANewCheckinWritesBothLinkedAtTheEntrysTime() =
        runTest {
            val id = repo.saveEntry(null, day, LocalTime.of(10, 30), "hello", CheckinChoice.New(5))
            val checkin = repo.checkinsFor(day).first().single()
            assertEquals(id, checkin.entryId)
            assertEquals(5, checkin.level)
            assertEquals(LocalTime.of(10, 30), checkin.time)
            assertEquals("hello", repo.getEntry(id)!!.text)
        }

    @Test
    fun savingANewEntryAttachedToAMissingCheckinRollsTheEntryBack() =
        runTest {
            val result = runCatching { repo.saveEntry(null, day, nine, "x", CheckinChoice.Attach(9_999)) }
            assertTrue(result.isFailure)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun savingAnEntryRejectsAnInvalidNewLevelAndRollsBack() =
        runTest {
            val result = runCatching { repo.saveEntry(null, day, nine, "x", CheckinChoice.New(9)) }
            assertTrue(result.isFailure)
            assertEquals(0, repo.entryCount())
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun savingAnEntryOnAnotherDateCannotAttachThatDaysCheckin() =
        runTest {
            val checkin = repo.addCheckin(other, nine, 3)
            val result = runCatching { repo.saveEntry(null, day, nine, "x", CheckinChoice.Attach(checkin)) }
            assertTrue(result.isFailure)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun savingWithChangedDateMovesTheOwnCheckinWhenKept() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val own = repo.addCheckin(day, LocalTime.of(9, 5), 4, id)
            repo.saveEntry(id, other, nine, "edited", CheckinChoice.Attach(own))
            assertEquals(other, repo.getCheckin(own)!!.date)
            assertEquals(id, repo.getCheckin(own)!!.entryId)
            assertEquals(other, repo.getEntry(id)!!.date)
        }

    @Test
    fun savingWithAnotherFreeCheckinAttachedLinksItAndLeavesTheOldOneInPlaceUnlinked() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val own = repo.addCheckin(day, nine, 4, id)
            val picked = repo.addCheckin(other, LocalTime.of(8, 0), 2)
            repo.saveEntry(id, other, nine, "e", CheckinChoice.Attach(picked))
            assertEquals(id, repo.getCheckin(picked)!!.entryId)
            assertNull(repo.getCheckin(own)!!.entryId)
            assertEquals(day, repo.getCheckin(own)!!.date)
        }

    @Test
    fun savingWithACheckinOfAnotherEntryAttachedFailsAndChangesNothing() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val theirs = repo.addEntry(day, nine, "theirs")
            val taken = repo.addCheckin(day, nine, 2, theirs)
            runCatching { repo.saveEntry(id, day, nine, "changed", CheckinChoice.Attach(taken)) }
                .onSuccess { throw AssertionError("expected the save to fail") }
            assertEquals(theirs, repo.getCheckin(taken)!!.entryId)
            assertEquals("e", repo.getEntry(id)!!.text)
        }

    @Test
    fun savingWithNoMoodUnlinksButKeepsTheCheckin() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val own = repo.addCheckin(day, nine, 4, id)
            repo.saveEntry(id, day, nine, "e", CheckinChoice.None)
            assertNull(repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun aFailedSaveOfAnExistingEntryChangesNothing() =
        runTest {
            val id = repo.addEntry(day, nine, "keep")
            val own = repo.addCheckin(day, nine, 4, id)
            val result = runCatching { repo.saveEntry(id, other, nine, "lost", CheckinChoice.Attach(9_999)) }
            assertTrue(result.isFailure)
            assertEquals("keep", repo.getEntry(id)!!.text)
            assertEquals(day, repo.getEntry(id)!!.date)
            assertEquals(id, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun deletingAnEntryKeepsItsCheckinAndUndoRestoresIdTimestampsAndLink() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            pinTimestamps(id)
            val checkin = repo.addCheckin(day, nine, 4, id)
            val before = repo.getEntry(id)!!

            val deleted = repo.deleteEntryForUndo(id)!!
            assertNull(repo.getEntry(id))
            assertNull(repo.getCheckin(checkin)!!.entryId)

            repo.restoreEntry(deleted)
            assertEquals(before, repo.getEntry(id))
            assertEquals(id, repo.getCheckin(checkin)!!.entryId)
        }

    @Test
    fun undoRestoresTheEntryUnlinkedWhenItsCheckinWasRelinkedMeanwhile() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val checkin = repo.addCheckin(day, nine, 4, id)
            val deleted = repo.deleteEntryForUndo(id)!!
            val newer = repo.addEntry(day, LocalTime.of(10, 0), "newer", checkin)

            repo.restoreEntry(deleted)

            assertNotNull(repo.getEntry(id))
            assertEquals(newer, repo.getCheckin(checkin)!!.entryId)
            assertNull(repo.checkinForEntry(id))
        }

    @Test
    fun undoRestoresTheEntryUnlinkedWhenItsCheckinWasDeletedMeanwhile() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val checkin = repo.addCheckin(day, nine, 4, id)
            val deleted = repo.deleteEntryForUndo(id)!!
            repo.deleteCheckinById(checkin)

            repo.restoreEntry(deleted)

            assertNotNull(repo.getEntry(id))
            assertNull(repo.checkinForEntry(id))
        }

    @Test
    fun undoingTwiceOrDeletingAMissingEntryDoesNothingExtra() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val deleted = repo.deleteEntryForUndo(id)!!
            assertNull(repo.deleteEntryForUndo(id))
            repo.restoreEntry(deleted)
            repo.restoreEntry(deleted)
            assertEquals(1, repo.entryCount())
        }

    @Test
    fun deletingACheckinAndUndoRestoresIdAndLink() =
        runTest {
            val id = repo.addEntry(day, nine, "e")
            val checkin = repo.addCheckin(day, LocalTime.of(9, 5), 4, id)
            val before = repo.getCheckin(checkin)!!

            val deleted = repo.deleteCheckinForUndo(checkin)!!
            assertNull(repo.getCheckin(checkin))
            repo.restoreCheckin(deleted)

            assertEquals(before, repo.getCheckin(checkin))
        }

    @Test
    fun undoRestoresACheckinUnlinkedWhenItsEntryIsGoneOrHasAnotherCheckin() =
        runTest {
            val gone = repo.addEntry(day, nine, "gone")
            val a = repo.addCheckin(day, nine, 4, gone)
            val deletedA = repo.deleteCheckinForUndo(a)!!
            repo.deleteEntryForUndo(gone)
            repo.restoreCheckin(deletedA)
            assertNull(repo.getCheckin(a)!!.entryId)

            val taken = repo.addEntry(day, nine, "taken")
            val b = repo.addCheckin(day, nine, 2, taken)
            val deletedB = repo.deleteCheckinForUndo(b)!!
            val c = repo.addCheckin(day, nine, 5, taken)
            repo.restoreCheckin(deletedB)
            assertNull(repo.getCheckin(b)!!.entryId)
            assertEquals(taken, repo.getCheckin(c)!!.entryId)
        }
}
