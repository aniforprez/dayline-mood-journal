package com.dayline.app.ui.editor

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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

/** Clearing an entry's own mood in the editor: nothing is written until Save, which deletes it in one transaction. */
@RunWith(RobolectricTestRunner::class)
class EditorClearMoodTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val main = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore

    private val today = LocalDate.of(2026, 11, 23)
    private val nine = LocalTime.of(9, 0)
    private val tenThirty = LocalTime.of(10, 30)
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

    private fun vm(
        entryId: Long? = null,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = main.track(EditorViewModel(repo, clock, handle, drafts, entryId, today))

    private suspend fun EditorViewModel.await(predicate: (EditorUi) -> Boolean): EditorUi =
        withContext(Dispatchers.Default) {
            withTimeout(10_000) {
                while (!predicate(ui)) delay(5)
                ui
            }
        }

    private suspend fun ready(vm: EditorViewModel) = vm.await { it.status != EditorStatus.LOADING }

    private fun roundTrip(bundle: Bundle): Bundle {
        val parcel = Parcel.obtain()
        parcel.writeBundle(bundle)
        parcel.setDataPosition(0)
        val copy = parcel.readBundle(javaClass.classLoader)!!
        parcel.recycle()
        return copy
    }

    /** An entry on [today] linked to a Good check-in; returns both ids. */
    private suspend fun linkedEntry(): Pair<Long, Long> {
        val id = repo.addEntry(today, nine, "e")
        return id to repo.addCheckin(today, tenThirty, 4, id)
    }

    @Test
    fun anEntryWithAMoodExposesItAsTheLinkedMood() =
        runBlocking {
            val (id, own) = linkedEntry()
            val ui = ready(vm(entryId = id))
            assertEquals(own, ui.linkedMood?.id)
            assertEquals(4, ui.linkedMood?.level)
            assertEquals(tenThirty, ui.linkedMood?.time)
            assertFalse(ui.moodCleared)
        }

    @Test
    fun aNewEntryAndAnEntryWithoutAMoodHaveNoLinkedMood() =
        runBlocking {
            assertNull(ready(vm()).linkedMood)
            val id = repo.addEntry(today, nine, "plain")
            assertNull(ready(vm(entryId = id)).linkedMood)
        }

    @Test
    fun clearingTheLinkedMoodThenSavingDeletesTheCheckinAndKeepsTheEntry() =
        runBlocking {
            val (id, own) = linkedEntry()
            val vm = vm(entryId = id)
            ready(vm)
            vm.onClearMood()
            assertTrue(vm.ui.moodCleared)
            assertEquals(CheckinChoice.None, vm.ui.choice)
            assertTrue(vm.ui.hasChanges)
            // Nothing is written until Save.
            assertEquals(id, repo.getCheckin(own)!!.entryId)
            vm.save().join()
            assertTrue(vm.ui.saved)
            assertNull(repo.getCheckin(own))
            assertEquals("e", repo.getEntry(id)!!.text)
            assertNull(repo.checkinForEntry(id))
        }

    @Test
    fun undoingTheClearRestoresTheLinkedMoodAndIsNoChange() =
        runBlocking {
            val (id, own) = linkedEntry()
            val vm = vm(entryId = id)
            ready(vm)
            vm.onClearMood()
            vm.onUndoClearMood()
            assertFalse(vm.ui.moodCleared)
            assertEquals(CheckinChoice.Attach(own), vm.ui.choice)
            assertFalse(vm.ui.hasChanges)
            vm.onTextChange("edited")
            vm.save().join()
            assertEquals(id, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun discardingAfterClearingKeepsTheCheckin() =
        runBlocking {
            val (id, own) = linkedEntry()
            val vm = vm(entryId = id)
            ready(vm)
            vm.onClearMood()
            vm.discard()
            assertEquals(id, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun theClearedMoodIsNotOfferedAmongTheChoices() =
        runBlocking {
            val (id, own) = linkedEntry()
            val other = repo.addCheckin(today, LocalTime.of(8, 5), 3)
            val vm = vm(entryId = id)
            ready(vm)
            vm.await { it.options.size == 2 }
            vm.onClearMood()
            val offered = vm.ui.offeredOptions.map { it.id }
            assertEquals(listOf(other), offered)
            assertTrue(own !in offered)
        }

    @Test
    fun clearingThenPickingAnotherCheckinDeletesTheOldOneAndLinksTheOther() =
        runBlocking {
            val (id, own) = linkedEntry()
            val other = repo.addCheckin(today, LocalTime.of(8, 5), 3)
            val vm = vm(entryId = id)
            ready(vm)
            vm.await { it.options.size == 2 }
            vm.onClearMood()
            vm.onChoiceChange(CheckinChoice.Attach(other))
            assertTrue(vm.ui.moodCleared)
            vm.save().join()
            assertNull(repo.getCheckin(own))
            assertEquals(id, repo.getCheckin(other)!!.entryId)
        }

    @Test
    fun clearingThenPickingANewFaceDeletesTheOldOneAndAddsTheNew() =
        runBlocking {
            val (id, own) = linkedEntry()
            val vm = vm(entryId = id)
            ready(vm)
            vm.onClearMood()
            vm.onChoiceChange(CheckinChoice.New(2))
            vm.save().join()
            assertNull(repo.getCheckin(own))
            assertEquals(2, repo.checkinForEntry(id)!!.level)
            assertEquals(1, repo.checkinCount())
        }

    @Test
    fun aFailedSaveAfterClearingRollsTheDeletionBack() =
        runBlocking {
            val (id, own) = linkedEntry()
            val vm = vm(entryId = id)
            ready(vm)
            vm.await { it.options.isNotEmpty() }
            vm.onClearMood()
            vm.onChoiceChange(CheckinChoice.Attach(9_999))
            vm.save().join()
            assertTrue(vm.ui.saveFailed)
            assertEquals(id, repo.getCheckin(own)!!.entryId)
        }

    @Test
    fun theClearedStateSurvivesProcessDeath() =
        runBlocking {
            val (id, own) = linkedEntry()
            val handle = SavedStateHandle()
            val first = vm(entryId = id, handle = handle)
            ready(first)
            first.onClearMood()

            val bundle = roundTrip(handle.savedStateProvider().saveState())
            val second = vm(entryId = id, handle = SavedStateHandle.createHandle(bundle, null))
            val ui = ready(second)
            assertTrue(ui.moodCleared)
            assertEquals(CheckinChoice.None, ui.choice)
            second.save().join()
            assertNull(repo.getCheckin(own))
        }
}
