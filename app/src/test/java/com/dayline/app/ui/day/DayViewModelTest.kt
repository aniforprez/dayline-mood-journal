package com.dayline.app.ui.day

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DayViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val main = MainDispatcherRule(dispatcher)

    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val today = LocalDate.of(2026, 11, 23)
    private val past = LocalDate.of(2026, 11, 20)
    private val nine = LocalTime.of(9, 0)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        scope.cancel()
        main.stopViewModels()
        db.close()
    }

    private fun vm(date: LocalDate = today): DayViewModel {
        val vm = main.track(DayViewModel(repo, date, clock))
        scope.launch { vm.state.collect {} }
        return vm
    }

    private suspend fun DayViewModel.awaitState(predicate: (DayUi) -> Boolean): DayUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last: ${state.value}")
        }

    @Test
    fun anEmptyDayIsLoadedWithNoItems() =
        runBlocking {
            val ui = vm().awaitState { it.loaded }
            assertEquals(emptyList<DayItem>(), ui.items)
            assertNull(ui.dayMood)
            assertFalse(ui.isExplicit)
            assertEquals(today, ui.date)
        }

    @Test
    fun itemsAreOneChronologicalTimelineAndTheDayMoodFollowsTheLatestCheckin() =
        runBlocking {
            val entry = repo.addEntry(today, LocalTime.of(12, 0), "lunch")
            repo.addCheckin(today, LocalTime.of(12, 0), 5, entry)
            repo.addCheckin(today, LocalTime.of(7, 0), 2)
            repo.addEntry(today, LocalTime.of(6, 0), "early")
            repo.addEntry(past, nine, "other day")
            val ui = vm().awaitState { it.items.size == 3 }
            // Entries: 1 lunch (12:00), 2 early (6:00). Check-ins: 1 linked to lunch (no row), 2 at 7:00.
            assertEquals(listOf("e2", "c2", "e1"), ui.items.map { it.key })
            assertEquals(5, ui.dayMood)
            assertFalse(ui.isExplicit)
        }

    private fun vm(order: Flow<TimelineOrder>): DayViewModel {
        val vm = main.track(DayViewModel(repo, today, clock, order))
        scope.launch { vm.state.collect {} }
        return vm
    }

    @Test
    fun newestFirstReversesTheTimelineButNotTheDayMood() =
        runBlocking {
            repo.addCheckin(today, LocalTime.of(9, 0), 2)
            repo.addCheckin(today, LocalTime.of(9, 0), 5) // a tie on time: the later id is the latest
            repo.addEntry(today, LocalTime.of(8, 0), "early")
            val oldest = vm(flowOf(TimelineOrder.OLDEST_FIRST)).awaitState { it.items.size == 3 }
            val newest = vm(flowOf(TimelineOrder.NEWEST_FIRST)).awaitState { it.items.size == 3 }
            assertEquals(listOf("e1", "c1", "c2"), oldest.items.map { it.key })
            assertEquals(oldest.items.reversed(), newest.items)
            assertEquals(5, oldest.dayMood)
            assertEquals(5, newest.dayMood)
        }

    @Test
    fun theOrderFollowsTheSettingWhileItIsShown() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(8, 0), "a")
            repo.addEntry(today, LocalTime.of(9, 0), "b")
            val order = MutableStateFlow(TimelineOrder.OLDEST_FIRST)
            val vm = vm(order)
            assertEquals(listOf("e1", "e2"), vm.awaitState { it.items.size == 2 }.items.map { it.key })
            order.value = TimelineOrder.NEWEST_FIRST
            assertEquals(listOf("e2", "e1"), vm.awaitState { it.items.firstOrNull()?.key == "e2" }.items.map { it.key })
        }

    @Test
    fun nothingIsLoadedUntilTheOrderIsKnown() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(8, 0), "a")
            val order = MutableSharedFlow<TimelineOrder>()
            val vm = vm(order)
            delay(300)
            assertFalse(vm.state.value.loaded)
            order.emit(TimelineOrder.NEWEST_FIRST)
            assertTrue(vm.awaitState { it.loaded }.items.isNotEmpty())
        }

    @Test
    fun setAndClearDayMoodWriteAndDeleteTheRow() =
        runBlocking {
            val vm = vm()
            repo.addCheckin(today, nine, 4)
            vm.setDayMood(2).join()
            assertEquals(2, repo.dayMood(today).first()?.level)
            val explicit = vm.awaitState { it.isExplicit }
            assertEquals(2, explicit.dayMood)

            vm.clearDayMood().join()
            assertNull(repo.dayMood(today).first())
            assertEquals(4, vm.awaitState { !it.isExplicit && it.dayMood == 4 }.dayMood)
        }

    @Test
    fun addCheckinUsesTheChosenTimeOnAPastDay() =
        runBlocking {
            val vm = vm(past)
            vm.addCheckin(4, LocalTime.of(23, 30)).join()
            val saved = repo.checkinsFor(past).first().single()
            assertEquals(LocalTime.of(23, 30), saved.time)
            assertEquals(4, saved.level)
        }

    @Test
    fun addCheckinRejectsFutureTimesTodayButAllowsNow() =
        runBlocking {
            val vm = vm()
            vm.addCheckin(4, LocalTime.of(20, 1)).join()
            assertEquals(0, repo.checkinCount())
            vm.addCheckin(4, LocalTime.of(20, 0)).join()
            assertEquals(1, repo.checkinCount())
        }

    @Test
    fun addCheckinRejectsAFutureDay() =
        runBlocking {
            vm(today.plusDays(1)).addCheckin(4, nine).join()
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun aCheckinLinkedToAnEntryOnAnotherDateStillShowsOnItsOwnDay() =
        runBlocking {
            val entry = repo.addEntry(past, nine, "e")
            repo.addCheckin(today, nine, 3, entry)
            val ui = vm().awaitState { it.items.isNotEmpty() }
            assertTrue(ui.items.single() is DayItem.MoodCheckinItem)
        }

    @Test
    fun deletingAnEntryKeepsItsCheckinAsARowAndUndoRestoresTheLink() =
        runBlocking {
            val vm = vm()
            val id = repo.addEntry(today, nine, "e")
            val checkin = repo.addCheckin(today, nine, 4, id)
            vm.awaitState { it.items.size == 1 }

            vm.deleteEntry(id).join()
            val deleted = vm.pendingDeletions.value.single()
            val after = vm.awaitState { it.items.singleOrNull() is DayItem.MoodCheckinItem }
            assertEquals(checkin, (after.items.single() as DayItem.MoodCheckinItem).id)

            vm.undoDelete(deleted).join()
            assertEquals(id, repo.getCheckin(checkin)!!.entryId)
            assertEquals("e", repo.getEntry(id)!!.text)
        }

    @Test
    fun undoRefersToItsOwnItemEvenAfterFurtherDeletions() =
        runBlocking {
            val vm = vm()
            val a = repo.addEntry(today, nine, "a")
            val b = repo.addEntry(today, LocalTime.of(10, 0), "b")
            val c = repo.addCheckin(today, LocalTime.of(11, 0), 3)

            vm.deleteEntry(a).join()
            val first = vm.pendingDeletions.value.single()
            vm.deleteEntry(b).join()
            vm.deleteCheckin(c).join()
            assertEquals(0, repo.entryCount() + repo.checkinCount())

            vm.undoDelete(first).join()
            assertEquals(listOf(a), repo.entriesFor(today).first().map { it.id })
            assertEquals(0, repo.checkinCount())
        }

    @Test
    fun everyDeletionStaysPendingInOrderUntilItIsUndoneOrDismissed() =
        runBlocking {
            val vm = vm()
            val a = repo.addEntry(today, nine, "a")
            val b = repo.addEntry(today, LocalTime.of(10, 0), "b")

            vm.deleteEntry(a).join()
            vm.deleteEntry(b).join()
            val pending = vm.pendingDeletions.value
            assertEquals(listOf(a, b), pending.map { (it as DeletedItem.Entry).deleted.entry.id })

            vm.undoDelete(pending[0]).join()
            assertEquals(listOf(pending[1]), vm.pendingDeletions.value)
            assertEquals("a", repo.getEntry(a)!!.text)

            vm.dismissDelete(pending[1])
            assertEquals(emptyList<DeletedItem>(), vm.pendingDeletions.value)
            assertNull(repo.getEntry(b))
        }

    @Test
    fun aRefusedCheckinIsReportedInsteadOfDroppedSilently() =
        runBlocking {
            val vm = vm()
            vm.addCheckin(3, LocalTime.of(21, 0)).join()
            withTimeoutOrNull(10.seconds) { vm.refusals.first() } ?: error("no refusal was reported")
            assertEquals(0, repo.checkinCount())

            vm.addCheckin(3, LocalTime.of(19, 0)).join()
            assertEquals(1, repo.checkinCount())
        }

    @Test
    fun aCheckinWithoutAPickedTimeIsAtNowToTheSecond() =
        runBlocking {
            val seconds = Clock.fixed(today.atTime(20, 0, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
            main.track(DayViewModel(repo, today, seconds)).addCheckin(4, null).join()
            val checkin = repo.checkinsFor(today).first().single()
            assertEquals(LocalTime.of(20, 0, 30), checkin.time)
        }

    @Test
    fun parseDateArgumentFallsBackToTodayForMalformedOrFutureDates() {
        assertEquals(past, parseDateArgument("2026-11-20", today))
        assertEquals(today, parseDateArgument("2026-11-23", today))
        assertEquals(today, parseDateArgument("2026-11-24", today))
        assertEquals(today, parseDateArgument("garbage", today))
        assertEquals(today, parseDateArgument("2026-13-40", today))
        assertEquals(today, parseDateArgument("", today))
        assertEquals(today, parseDateArgument(null, today))
        assertEquals(today, parseDateArgument("+999999999-01-01", today))
    }
}
