package com.dayline.app.ui.editor

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.domain.MoodResolver
import com.dayline.app.ui.quickentry.QUICK_ENTRY_DRAFT_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val main = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore

    private val today = LocalDate.of(2026, 11, 23)
    private val past = LocalDate.of(2026, 11, 20)
    private val nine = LocalTime.of(9, 0)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        drafts = DraftStore(File(folder.root, "drafts"))
    }

    @After
    fun tearDown() {
        main.stopViewModels()
        db.close()
    }

    /** A clock a test can move, to model travel, a clock correction or time passing. */
    private class MovableClock(
        var now: LocalDateTime,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now.toInstant(ZoneOffset.UTC)
    }

    private fun vm(
        entryId: Long? = null,
        date: LocalDate = today,
        handle: SavedStateHandle = SavedStateHandle(),
        useClock: Clock = clock,
        initialText: String = "",
    ) = main.track(EditorViewModel(repo, useClock, handle, drafts, entryId, date, initialText))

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
    fun aNewEntryWithAnInitialTextStartsWithItAndCountsAsChanged() =
        runBlocking {
            drafts.write(QUICK_ENTRY_DRAFT_ID, "carried over")
            val vm = vm(initialText = "carried over")
            val ui = ready(vm)
            assertEquals("carried over", ui.text)
            assertTrue("leaving it asks to discard", ui.hasChanges)
            assertTrue(ui.canSave)
            assertEquals(0, repo.entryCount())
        }

    @Test
    fun theEditorThatTakesTheQuickDraftsTextStoresItsOwnDraftThenDeletesTheQuickOne() =
        runBlocking {
            drafts.write(QUICK_ENTRY_DRAFT_ID, "carried over")
            val handle = SavedStateHandle()
            ready(vm(handle = handle, initialText = "carried over"))
            assertEquals("carried over", drafts.read(handle.get<String>("draftId")!!))
            assertNull(drafts.read(QUICK_ENTRY_DRAFT_ID))
        }

    @Test
    fun aNewerQuickDraftIsNotDeletedNorTakenByAnEditorWithAnOlderText() =
        runBlocking {
            drafts.write(QUICK_ENTRY_DRAFT_ID, "written later")
            assertEquals("", ready(vm(initialText = "carried over")).text)
            assertEquals("written later", drafts.read(QUICK_ENTRY_DRAFT_ID))
        }

    @Test
    fun aHeldTextWhoseQuickDraftWasSavedOrClearedMeanwhileIsNotTakenAgain() =
        runBlocking {
            // The tile's drawer saved (or cleared) the draft while the link waited: a second Save would duplicate it.
            assertEquals("", ready(vm(initialText = "carried over")).text)
        }

    @Test
    fun anInitialTextSurvivesRestoringTheStateAfterProcessDeath() =
        runBlocking {
            drafts.write(QUICK_ENTRY_DRAFT_ID, "carried over")
            val handle = SavedStateHandle()
            val first = vm(handle = handle, initialText = "carried over")
            ready(first)
            val (bundle, _) = roundTrip(handle.savedStateProvider().saveState())
            val second = vm(handle = SavedStateHandle.createHandle(bundle, null))
            assertEquals("carried over", ready(second).text)
        }

    @Test
    fun aRestoredChoiceThatNowBelongsToAnotherEntryIsResetAndSaveSucceeds() =
        runBlocking {
            val id = repo.addEntry(past, nine, "stored")
            val free = repo.addCheckin(past, nine, 4)
            val handle = SavedStateHandle()
            val first = vm(entryId = id, date = past, handle = handle)
            ready(first)
            first.onTextChange("edited")
            first.onChoiceChange(CheckinChoice.Attach(free))
            val (bundle, _) = roundTrip(handle.savedStateProvider().saveState())
            // Meanwhile another entry takes the check-in; a second free one stays on offer.
            repo.addEntry(past, LocalTime.of(10, 0), "other", checkinId = free)
            repo.addCheckin(past, LocalTime.of(11, 0), 2)

            val second = vm(entryId = id, date = past, handle = SavedStateHandle.createHandle(bundle, null))
            val ui = second.await { it.status == EditorStatus.READY && it.options.isNotEmpty() }
            assertEquals(CheckinChoice.None, ui.choice)
            second.save().join()
            assertTrue(second.ui.saved)
            assertFalse(second.ui.saveFailed)
        }

    @Test
    fun anEmptyInitialTextIsNotAChange() =
        runBlocking {
            val ui = ready(vm(initialText = ""))
            assertFalse(ui.hasChanges)
        }

    @Test
    fun theInitialTextIsOnlyForANewEntry() =
        runBlocking {
            val id = repo.addEntry(past, nine, "stored")
            assertEquals("stored", ready(vm(entryId = id, date = past, initialText = "ignored")).text)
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
            // A queued main dispatcher holds the first save open (it has not started) while the second tap comes.
            val queued = StandardTestDispatcher()
            Dispatchers.setMain(queued)
            val vm = vm()
            ready(vm)
            vm.onTextChange("once")
            val first = vm.save()
            assertTrue(vm.ui.saving)
            assertTrue(first.isActive)
            assertEquals(0, repo.entryCount())

            val second = vm.save()
            assertTrue("the second tap must not start a save", second.isCompleted)

            withContext(Dispatchers.Default) {
                withTimeout(10_000) {
                    while (!first.isCompleted) {
                        queued.scheduler.advanceUntilIdle()
                        delay(5)
                    }
                }
            }
            assertEquals(1, repo.entryCount())
            assertTrue(vm.ui.saved)
            // Stop the view model's coroutines while their queued dispatcher is still main and can run the
            // cancellation, then go back to the dispatcher that runs at once.
            val context = vm.viewModelScope.coroutineContext
            context.job.cancel()
            queued.scheduler.advanceUntilIdle()
            Dispatchers.setMain(main.dispatcher)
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
            // The options for the new date arrive from the database flow a moment later.
            val moved = vm.await { it.date == past && it.options.any { option -> option.id == own } }
            assertEquals(CheckinChoice.Attach(own), moved.choice)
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
    fun optionsAreThatDaysCheckinsNotTiedToAnotherEntry() =
        runBlocking {
            val mine = repo.addEntry(today, nine, "mine")
            val theirs = repo.addEntry(today, LocalTime.of(10, 0), "theirs")
            val a = repo.addCheckin(today, nine, 3, mine)
            val b = repo.addCheckin(today, LocalTime.of(10, 0), 4, theirs)
            val c = repo.addCheckin(today, LocalTime.of(11, 0), 5)
            repo.addCheckin(past, nine, 1)
            val vm = vm(entryId = mine)
            ready(vm)
            val options = vm.await { it.options.isNotEmpty() }.options.map { it.id }
            assertEquals(setOf(a, c), options.toSet())
            assertFalse(b in options)
        }

    @Test
    fun aNewEntryIsNotOfferedACheckinLinkedToAnEntry() =
        runBlocking {
            val theirs = repo.addEntry(today, nine, "theirs")
            repo.addCheckin(today, nine, 4, theirs)
            val free = repo.addCheckin(today, LocalTime.of(11, 0), 5)
            val vm = vm()
            ready(vm)
            assertEquals(listOf(free), vm.await { it.options.isNotEmpty() }.options.map { it.id })
        }

    @Test
    fun attachingAFreeCheckinLinksItToTheEntry() =
        runBlocking {
            val mine = repo.addEntry(today, nine, "mine")
            val free = repo.addCheckin(today, LocalTime.of(10, 0), 4)
            val vm = vm(entryId = mine)
            ready(vm)
            vm.await { it.options.isNotEmpty() }
            vm.onChoiceChange(CheckinChoice.Attach(free))
            vm.save().join()
            assertEquals(mine, repo.getCheckin(free)!!.entryId)
        }

    @Test
    fun savingNeverMovesACheckinFromAnotherEntry() =
        runBlocking {
            val mine = repo.addEntry(today, nine, "mine")
            val theirs = repo.addEntry(today, LocalTime.of(10, 0), "theirs")
            val b = repo.addCheckin(today, LocalTime.of(10, 0), 4, theirs)
            val vm = vm(entryId = mine)
            ready(vm)
            vm.await { it.options.isEmpty() }
            vm.onChoiceChange(CheckinChoice.Attach(b))
            vm.save().join()
            assertEquals(theirs, repo.getCheckin(b)!!.entryId)
            assertEquals(mine, repo.getEntry(mine)!!.id)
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

    @Test
    fun aRestoredNewEntryDraftWithAChangedDateOffersThatDaysCheckins() =
        runBlocking {
            val onPast = repo.addCheckin(past, nine, 4)
            repo.addCheckin(today, nine, 2)
            val handle = SavedStateHandle()
            val first = vm(handle = handle)
            ready(first)
            first.onDateChange(past)
            first.onTextChange("t")

            val (bundle, _) = roundTrip(handle.savedStateProvider().saveState())
            val second = vm(handle = SavedStateHandle.createHandle(bundle, null))
            val ui = second.await { it.options.isNotEmpty() }
            assertEquals(past, ui.date)
            assertEquals(listOf(onPast), ui.options.map { it.id })
        }

    @Test
    fun aDraftOlderThanAWeekIsNotPrunedWhileItIsBeingRestored() =
        runBlocking {
            val handle = SavedStateHandle()
            val first = vm(handle = handle)
            ready(first)
            first.onTextChange("old words")
            handle.savedStateProvider().saveState()
            val file = drafts.fileFor(handle.get<String>("draftId")!!)
            file.setLastModified(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)

            val second = vm(handle = handle)
            assertEquals("old words", ready(second).text)
            withContext(Dispatchers.Default) { delay(300) } // the background prune has had time to run
            assertTrue("the active draft file was pruned", file.exists())
            assertEquals("old words", drafts.read(handle.get<String>("draftId")!!))
        }

    @Test
    fun theQuickEntryDraftIsNotPrunedWhenTheEditorOpens() =
        runBlocking {
            drafts.write(QUICK_ENTRY_DRAFT_ID, "waiting")
            drafts.fileFor(QUICK_ENTRY_DRAFT_ID).setLastModified(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)

            ready(vm())
            withContext(Dispatchers.Default) { delay(300) } // the background prune has had time to run
            assertEquals("waiting", drafts.read(QUICK_ENTRY_DRAFT_ID))
        }

    @Test
    fun anUneditedExistingTimestampThatNowLooksFutureStillSaves() =
        runBlocking {
            val id = repo.addEntry(today, LocalTime.of(21, 0), "from another time zone")
            val vm = vm(entryId = id)
            ready(vm)
            vm.onTextChange("edited")
            vm.save().join()
            assertTrue(vm.ui.saved)
            assertFalse(vm.ui.saveInFuture)
            assertEquals("edited", repo.getEntry(id)!!.text)
            assertEquals(LocalTime.of(21, 0), repo.getEntry(id)!!.time)
        }

    @Test
    fun anUntouchedNewEntryIsClampedToNowWhenTheClockWentBack() =
        runBlocking {
            val moving = MovableClock(today.atTime(20, 0))
            val vm = vm(useClock = moving)
            ready(vm)
            vm.onTextChange("flight")
            moving.now = today.atTime(19, 0)
            vm.save().join()
            assertTrue(vm.ui.saved)
            val entry = repo.entriesFor(today).first().single()
            assertEquals(LocalTime.of(19, 0), entry.time)
        }

    @Test
    fun aPickedTimeThatIsNowInTheFutureIsRejectedWithItsOwnMessage() =
        runBlocking {
            val moving = MovableClock(today.atTime(20, 0))
            val vm = vm(useClock = moving)
            ready(vm)
            vm.onTextChange("x")
            vm.onTimeChange(LocalTime.of(19, 30))
            moving.now = today.atTime(19, 0)
            vm.save().join()
            assertTrue(vm.ui.saveInFuture)
            assertFalse(vm.ui.saveFailed)
            assertFalse(vm.ui.saved)
            assertEquals(0, repo.entryCount())

            vm.onTimeChange(LocalTime.of(18, 0))
            assertFalse(vm.ui.saveInFuture)
            vm.save().join()
            assertEquals(1, repo.entryCount())
        }

    @Test
    fun aMoodSavedAfterAHomeCheckinInTheSameMinuteIsTheLatest() =
        runBlocking {
            val seconds = MovableClock(today.atTime(20, 0, 30))
            repo.addCheckin(today, LocalTime.of(20, 0, 10), 3)
            val vm = vm(useClock = seconds)
            ready(vm)
            vm.onTextChange("later")
            vm.onChoiceChange(CheckinChoice.New(5))
            vm.save().join()
            val checkins = repo.checkinsFor(today).first()
            assertEquals(5, MoodResolver.resolveDayMood(checkins, null))
        }

    @Test
    fun confirmingTheDatePickerWithoutChangingTheDateKeepsTheAttachedMood() =
        runBlocking {
            val checkin = repo.addCheckin(today, nine, 4)
            val vm = vm()
            ready(vm)
            vm.onChoiceChange(CheckinChoice.Attach(checkin))
            vm.onDateChange(today)
            assertEquals(CheckinChoice.Attach(checkin), vm.ui.choice)
        }

    @Test
    fun anAttachedCheckinThatDisappearsResetsTheChoiceAndSaveStillWorks() =
        runBlocking {
            val checkin = repo.addCheckin(today, nine, 4)
            val vm = vm()
            ready(vm)
            vm.await { it.options.isNotEmpty() }
            vm.onChoiceChange(CheckinChoice.Attach(checkin))
            vm.onTextChange("hello")
            repo.deleteCheckinById(checkin)
            vm.await { it.choice == CheckinChoice.None }

            vm.save().join()
            assertFalse(vm.ui.saveFailed)
            assertEquals(1, repo.entryCount())
        }
}
