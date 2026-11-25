package com.dayline.app.ui.editor

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore

    private val today = LocalDate.of(2026, 11, 23)
    private val past = LocalDate.of(2026, 11, 20)
    private val nine = LocalTime.of(9, 0)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        drafts = DraftStore(File(folder.root, "drafts"))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun vm(
        entryId: Long? = null,
        date: LocalDate = today,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = EditorViewModel(repo, clock, handle, drafts, entryId, date)

    private suspend fun EditorViewModel.await(predicate: (EditorUi) -> Boolean): EditorUi =
        withContext(Dispatchers.Default) {
            withTimeout(10_000) {
                while (!predicate(ui)) delay(5)
                ui
            }
        }

    private suspend fun ready(vm: EditorViewModel) = vm.await { it.status != EditorStatus.LOADING }

    private fun roundTrip(bundle: Bundle): Pair<Bundle, Int> {
        val parcel = Parcel.obtain()
        parcel.writeBundle(bundle)
        val size = parcel.dataSize()
        parcel.setDataPosition(0)
        val copy = parcel.readBundle(javaClass.classLoader)!!
        parcel.recycle()
        return copy to size
    }

    @Test
    fun aNewEntryStartsBlankAtTheCurrentClockTimeEvenOnAPastDay() =
        runBlocking {
            val ui = ready(vm(date = past))
            assertEquals(EditorStatus.READY, ui.status)
            assertTrue(ui.isNew)
            assertEquals(past, ui.date)
            assertEquals(LocalTime.of(20, 0), ui.time)
            assertEquals("", ui.text)
            assertEquals(CheckinChoice.None, ui.choice)
            assertFalse(ui.hasChanges)
            assertFalse(ui.canSave)
        }

    @Test
    fun aFutureStartDateFallsBackToToday() =
        runBlocking {
            assertEquals(today, ready(vm(date = today.plusDays(3))).date)
        }

    @Test
    fun saveNeedsNonBlankText() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onTextChange("   \n ")
            assertTrue(vm.ui.hasChanges)
            assertFalse(vm.ui.canSave)
            vm.onTextChange("x")
            assertTrue(vm.ui.canSave)
        }

    @Test
    fun textIsStoredExactlyAsTyped() =
        runBlocking {
            val vm = vm()
            ready(vm)
            val typed = "  leading, trailing\n\n"
            vm.onTextChange(typed)
            vm.save().join()
            val entries = repo.entriesFor(today).first()
            assertEquals(typed, entries.single().text)
        }

    @Test
    fun savingInsertsTheEntryAttachesTheChosenCheckinAndReportsSaved() =
        runBlocking {
            val checkin = repo.addCheckin(today, nine, 4)
            val vm = vm()
            ready(vm)
            vm.onTextChange("hello")
            vm.onChoiceChange(CheckinChoice.Attach(checkin))
            vm.save().join()
            val entry = repo.entriesFor(today).first().single()
            assertEquals(entry.id, repo.getCheckin(checkin)!!.entryId)
            assertTrue(vm.ui.saved)
            assertFalse(vm.ui.hasChanges && !vm.ui.saved)
        }

    @Test
    fun savingWithANewCheckinAddsItAtTheEntrysTime() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onTextChange("hello")
            vm.onTimeChange(LocalTime.of(7, 45))
            vm.onChoiceChange(CheckinChoice.New(2))
            vm.save().join()
            val checkin = repo.checkinsFor(today).first().single()
            assertEquals(2, checkin.level)
            assertEquals(LocalTime.of(7, 45), checkin.time)
            val entries = repo.entriesFor(today).first()
            assertEquals(entries.single().id, checkin.entryId)
        }

    @Test
    fun nothingIsWrittenUntilSave() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onTextChange("draft")
            vm.onChoiceChange(CheckinChoice.New(3))
            assertEquals(0, repo.entryCount())
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun doubleTappingSaveSavesOnce() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onTextChange("once")
            val first = vm.save()
            val second = vm.save()
            first.join()
            second.join()
            assertEquals(1, repo.entryCount())
        }

    @Test
    fun aFailedSaveKeepsTheTextShowsAnErrorAndCanBeRetried() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onTextChange("keep me")
            vm.onChoiceChange(CheckinChoice.Attach(9_999))
            vm.save().join()
            assertEquals("keep me", vm.ui.text)
            assertTrue(vm.ui.saveFailed)
            assertFalse(vm.ui.saved)
            assertFalse(vm.ui.saving)
            assertEquals(0, repo.entryCount())

            vm.onChoiceChange(CheckinChoice.None)
            assertFalse(vm.ui.saveFailed)
            vm.save().join()
            assertEquals(1, repo.entryCount())
        }

    @Test
    fun futureDatesAndTimesAreRejected() =
        runBlocking {
            val vm = vm()
            ready(vm)
            vm.onDateChange(today.plusDays(1))
            assertEquals(today, vm.ui.date)
            vm.onTimeChange(LocalTime.of(20, 1))
            assertEquals(LocalTime.of(20, 0), vm.ui.time)
            vm.onTimeChange(LocalTime.of(19, 0))
            assertEquals(LocalTime.of(19, 0), vm.ui.time)
        }

    @Test
    fun movingToTodayClampsATimeThatWouldBeInTheFuture() =
        runBlocking {
            val vm = vm(date = past)
            ready(vm)
            vm.onTimeChange(LocalTime.of(23, 0))
            assertEquals(LocalTime.of(23, 0), vm.ui.time)
            vm.onDateChange(today)
            assertEquals(LocalTime.of(20, 0), vm.ui.time)
        }

    @Test
    fun anEditStartsUnchangedAndSaveNeedsARealChange() =
        runBlocking {
            val id = repo.addEntry(past, nine, "orig")
            val vm = vm(entryId = id)
            val ui = ready(vm)
            assertFalse(ui.isNew)
            assertEquals("orig", ui.text)
            assertEquals(past, ui.date)
            assertEquals(nine, ui.time)
            assertFalse(ui.canSave)

            vm.onTextChange("orig!")
            assertTrue(vm.ui.canSave)
            vm.onTextChange("orig")
            assertFalse(vm.ui.hasChanges)

            vm.onTextChange("changed")
            vm.save().join()
            assertEquals("changed", repo.getEntry(id)!!.text)
            assertEquals(1, repo.entryCount())
        }

    @Test
    fun aMissingEntryShowsNotFound() =
        runBlocking {
            assertEquals(EditorStatus.NOT_FOUND, ready(vm(entryId = 404)).status)
        }

    @Test
    fun changingTheDateMovesTheEntrysOwnCheckinWithIt() =
        runBlocking {
            val id = repo.addEntry(today, nine, "e")
            val own = repo.addCheckin(today, LocalTime.of(9, 5), 4, id)
            val vm = vm(entryId = id)
            assertEquals(CheckinChoice.Attach(own), ready(vm).choice)

            vm.onDateChange(past)
            assertEquals(CheckinChoice.Attach(own), vm.ui.choice)
            assertTrue(vm.ui.options.any { it.id == own })
            vm.save().join()

            assertEquals(past, repo.getCheckin(own)!!.date)
            assertEquals(LocalTime.of(9, 5), repo.getCheckin(own)!!.time)
            assertEquals(id, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun changingTheDateResetsAnAttachedChoiceThatNoLongerFits() =
        runBlocking {
            val other = repo.addCheckin(today, nine, 4)
            val vm = vm()
            ready(vm)
            vm.onChoiceChange(CheckinChoice.Attach(other))
            vm.onDateChange(past)
            assertEquals(CheckinChoice.None, vm.ui.choice)

            vm.onChoiceChange(CheckinChoice.New(5))
            vm.onDateChange(today)
            assertEquals(CheckinChoice.New(5), vm.ui.choice)
        }

    @Test
    fun optionsListThatDaysCheckinsAndMarkThoseLinkedElsewhere() =
        runBlocking {
            val mine = repo.addEntry(today, nine, "mine")
            val theirs = repo.addEntry(today, LocalTime.of(10, 0), "theirs")
            val a = repo.addCheckin(today, nine, 3, mine)
            val b = repo.addCheckin(today, LocalTime.of(10, 0), 4, theirs)
            val c = repo.addCheckin(today, LocalTime.of(11, 0), 5)
            repo.addCheckin(past, nine, 1)
            val vm = vm(entryId = mine)
            ready(vm)
            val options = vm.await { it.options.size == 3 }.options.associateBy { it.id }
            assertFalse(options.getValue(a).linkedElsewhere)
            assertTrue(options.getValue(b).linkedElsewhere)
            assertFalse(options.getValue(c).linkedElsewhere)
        }

    @Test
    fun attachingAnotherEntrysCheckinMovesTheLink() =
        runBlocking {
            val mine = repo.addEntry(today, nine, "mine")
            val theirs = repo.addEntry(today, LocalTime.of(10, 0), "theirs")
            val b = repo.addCheckin(today, LocalTime.of(10, 0), 4, theirs)
            val vm = vm(entryId = mine)
            ready(vm)
            vm.onChoiceChange(CheckinChoice.Attach(b))
            vm.save().join()
            assertEquals(mine, repo.getCheckin(b)!!.entryId)
            assertNull(repo.checkinForEntry(theirs))
        }

    @Test
    fun theDraftSurvivesProcessDeathAndIsNotOverwrittenWhenTheEntryReloads() =
        runBlocking {
            val id = repo.addEntry(past, nine, "original")
            val handle = SavedStateHandle()
            val first = vm(entryId = id, handle = handle)
            ready(first)
            first.onTextChange("typed but unsaved")
            first.onDateChange(today.minusDays(1))
            first.onTimeChange(LocalTime.of(6, 15))
            first.onChoiceChange(CheckinChoice.New(5))

            val (bundle, _) = roundTrip(handle.savedStateProvider().saveState())
            val second = vm(entryId = id, handle = SavedStateHandle.createHandle(bundle, null))
            val ui = ready(second)

            assertEquals("typed but unsaved", ui.text)
            assertEquals(today.minusDays(1), ui.date)
            assertEquals(LocalTime.of(6, 15), ui.time)
            assertEquals(CheckinChoice.New(5), ui.choice)
            assertTrue(ui.hasChanges)
        }

    @Test
    fun aNewEntryDraftSurvivesProcessDeath() =
        runBlocking {
            val handle = SavedStateHandle()
            val first = vm(date = past, handle = handle)
            ready(first)
            first.onTextChange("night thoughts")
            val (bundle, _) = roundTrip(handle.savedStateProvider().saveState())
            val ui = ready(vm(date = past, handle = SavedStateHandle.createHandle(bundle, null)))
            assertEquals("night thoughts", ui.text)
            assertTrue(ui.hasChanges)
        }

    @Test
    fun aVeryLargeEntryNeverGoesThroughTheSavedStateBundle() =
        runBlocking {
            val huge = "lorem ipsum dolor sit amet\n".repeat(150_000) // about 4 MB
            val handle = SavedStateHandle()
            val first = vm(handle = handle)
            ready(first)
            first.onTextChange(huge)

            val (bundle, size) = roundTrip(handle.savedStateProvider().saveState())
            assertTrue("saved state is $size bytes", size < 4_096)

            val ui = ready(vm(handle = SavedStateHandle.createHandle(bundle, null)))
            assertEquals(huge, ui.text)
        }

    @Test
    fun theDraftFileIsRemovedAfterSaveAndAfterDiscard() =
        runBlocking {
            val saveHandle = SavedStateHandle()
            val saving = vm(handle = saveHandle)
            ready(saving)
            saving.onTextChange("a")
            saveHandle.savedStateProvider().saveState()
            assertEquals(1, drafts.count())
            saving.save().join()
            assertEquals(0, drafts.count())

            val discardHandle = SavedStateHandle()
            val discarding = vm(handle = discardHandle)
            ready(discarding)
            discarding.onTextChange("b")
            discardHandle.savedStateProvider().saveState()
            assertEquals(1, drafts.count())
            discarding.discard()
            assertEquals(0, drafts.count())
        }

    @Test
    fun noDraftFileIsWrittenWhenNothingChanged() =
        runBlocking {
            val handle = SavedStateHandle()
            ready(vm(handle = handle))
            handle.savedStateProvider().saveState()
            assertEquals(0, drafts.count())
        }
}
