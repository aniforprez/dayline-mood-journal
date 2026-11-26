package com.dayline.app.ui.calendar

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** Room answers on its own threads, so these tests use `runBlocking` and wait for the state they expect. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CalendarViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private val order = MutableStateFlow(TimelineOrder.OLDEST_FIRST)

    private val today = LocalDate.of(2026, 11, 23)
    private val november = YearMonth.of(2026, 11)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)

    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    /** Today's date moves with the test scheduler's virtual time. */
    private class TestClock(
        private val scheduler: TestCoroutineScheduler,
        private val start: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = error("not used")

        override fun instant(): Instant = start.plusMillis(scheduler.currentTime)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY) =
        CalendarViewModel(repo, clock, order, firstDayOfWeek)

    private suspend fun CalendarViewModel.awaitState(predicate: (CalendarUi) -> Boolean): CalendarUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last state: ${state.value}")
        }

    private val CalendarUi.lastWeek get() = weeks.last()

    private val CalendarUi.days get() = weeks.flatten().filterNotNull()

    private fun CalendarUi.day(date: LocalDate) = days.single { it.date == date }

    @Test
    fun mondayStartPutsNovember2026SixDaysIntoTheFirstWeek() =
        runBlocking {
            val ui = viewModel(DayOfWeek.MONDAY).awaitState { it.loaded }
            assertEquals(november, ui.month)
            // 1 November 2026 is a Sunday: six empty cells, then the 1st; six weeks in all.
            assertEquals(6, ui.weeks.size)
            assertTrue(ui.weeks.all { it.size == 7 })
            assertEquals(List(6) { null }, ui.weeks[0].take(6).map { it?.date })
            assertEquals(november.atDay(1), ui.weeks[0][6]?.date)
            assertEquals(november.atDay(30), ui.lastWeek.first()?.date)
            assertTrue(ui.lastWeek.drop(1).all { it == null })
        }

    @Test
    fun sundayStartPutsNovember2026OnTheFirstColumn() =
        runBlocking {
            val ui = viewModel(DayOfWeek.SUNDAY).awaitState { it.loaded }
            assertEquals(5, ui.weeks.size)
            assertEquals(november.atDay(1), ui.weeks[0][0]?.date)
            assertEquals(november.atDay(7), ui.weeks[0][6]?.date)
            assertEquals(november.atDay(29), ui.lastWeek[0]?.date)
            assertEquals(november.atDay(30), ui.lastWeek[1]?.date)
            assertTrue(ui.lastWeek.drop(2).all { it == null })
        }

    @Test
    fun everyDayOfTheMonthAppearsOnceInOrder() =
        runBlocking {
            val ui = viewModel().awaitState { it.loaded }
            assertEquals((1..30).map { november.atDay(it) }, ui.days.map { it.date })
        }

    @Test
    fun aDayWithTwoEntriesHasTwoAndItsEffectiveMood() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            repo.addEntry(day, LocalTime.of(9, 0), "one")
            repo.addEntry(day, LocalTime.of(10, 0), "two")
            repo.addCheckin(day, LocalTime.of(8, 0), 2)
            repo.addCheckin(day, LocalTime.of(18, 0), 4)
            val explicitDay = LocalDate.of(2026, 11, 11)
            repo.addCheckin(explicitDay, LocalTime.of(8, 0), 4)
            repo.setDayMood(explicitDay, 1)

            val ui =
                viewModel().awaitState {
                    it.loaded && it.day(day).entryCount == 2 && it.day(explicitDay).isExplicit
                }

            assertEquals(2, ui.day(day).entryCount)
            // The latest check-in decides when the user has not set the day's mood.
            assertEquals(4, ui.day(day).moodLevel)
            assertFalse(ui.day(day).isExplicit)
            assertEquals(1, ui.day(explicitDay).moodLevel)
            assertNull(ui.day(LocalDate.of(2026, 11, 12)).moodLevel)
        }

    @Test
    fun theSelectedDayStartsAsTodayAndShowsItsTimelineInOrder() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(13, 0), "afternoon")
            repo.addEntry(today, LocalTime.of(8, 0), "morning")
            repo.addCheckin(today, LocalTime.of(10, 0), 3)
            repo.addEntry(today.minusDays(1), LocalTime.of(7, 0), "yesterday")

            val ui = viewModel().awaitState { it.selectedItems.size == 3 }

            assertEquals(today, ui.selected)
            // Entries have ids 1 and 2 (afternoon, morning) and the check-in has id 1.
            assertEquals(listOf("e2", "c1", "e1"), ui.selectedItems.map { it.key })
        }

    @Test
    fun aCheckinLinkedToAnEntryOnlyShowsOnThatEntry() =
        runBlocking {
            val entryId = repo.addEntry(today, LocalTime.of(9, 0), "linked")
            repo.addCheckin(today, LocalTime.of(9, 0), 5, entryId)
            repo.addCheckin(today, LocalTime.of(11, 0), 2)

            val ui = viewModel().awaitState { it.selectedItems.size == 2 }

            assertEquals(listOf("e$entryId", "c2"), ui.selectedItems.map { it.key })
        }

    @Test
    fun selectingADayShowsItsItemsAndChangingTheOrderReordersThem() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            repo.addEntry(day, LocalTime.of(8, 0), "first")
            repo.addCheckin(day, LocalTime.of(12, 0), 3)
            repo.addEntry(day, LocalTime.of(18, 0), "last")
            val vm = viewModel()

            vm.select(day)
            val oldestFirst = vm.awaitState { it.selected == day && it.selectedItems.size == 3 }
            assertEquals(listOf("e1", "c1", "e2"), oldestFirst.selectedItems.map { it.key })

            order.value = TimelineOrder.NEWEST_FIRST
            val newestFirst = vm.awaitState { it.selectedItems.firstOrNull()?.key == "e2" }
            assertEquals(listOf("e2", "c1", "e1"), newestFirst.selectedItems.map { it.key })
        }

    @Test
    fun aFutureOrOutOfMonthDayCannotBeSelected() =
        runBlocking {
            val vm = viewModel()
            vm.awaitState { it.loaded }
            vm.select(today.plusDays(1))
            vm.select(LocalDate.of(2026, 10, 31))
            assertEquals(today, vm.awaitState { it.loaded }.selected)
        }

    @Test
    fun changingTheMonthRequeriesAndDropsASelectionOutsideIt() =
        runBlocking {
            val october = YearMonth.of(2026, 10)
            repo.addEntry(LocalDate.of(2026, 10, 5), LocalTime.of(9, 0), "october")
            repo.setDayMood(LocalDate.of(2026, 10, 5), 5)
            repo.addEntry(today, LocalTime.of(9, 0), "november")
            val vm = viewModel()
            vm.awaitState { it.loaded && it.day(today).entryCount == 1 }

            vm.setMonth(october)
            val ui = vm.awaitState { it.month == october && it.loaded }

            assertEquals(1, ui.day(LocalDate.of(2026, 10, 5)).entryCount)
            assertEquals(5, ui.day(LocalDate.of(2026, 10, 5)).moodLevel)
            assertEquals(31, ui.days.size)
            assertNull(ui.selected)
            assertTrue(ui.selectedItems.isEmpty())

            vm.setMonth(november)
            // Today is not selected again by going back.
            assertNull(vm.awaitState { it.month == november && it.loaded }.selected)
        }

    @Test
    fun theShownMonthUpdatesWhenTheDataChanges() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            val vm = viewModel()
            val empty = vm.awaitState { it.loaded }
            assertEquals(0, empty.day(day).entryCount)

            repo.addEntry(day, LocalTime.of(9, 0), "new")
            assertEquals(1, vm.awaitState { it.day(day).entryCount == 1 }.day(day).entryCount)

            repo.addCheckin(day, LocalTime.of(9, 0), 3)
            assertEquals(3, vm.awaitState { it.day(day).moodLevel == 3 }.day(day).moodLevel)

            repo.setDayMood(day, 5)
            assertTrue(vm.awaitState { it.day(day).moodLevel == 5 }.day(day).isExplicit)

            repo.clearDayMood(day)
            assertFalse(vm.awaitState { it.day(day).moodLevel == 3 }.day(day).isExplicit)
        }

    @Test
    fun theUiReportsTodayForDisablingFutureDays() =
        runBlocking {
            assertEquals(today, viewModel().awaitState { it.loaded }.today)
        }

    @Test
    fun setMonthNeverGoesPastTheCurrentMonth() =
        runBlocking {
            val vm = viewModel()
            vm.setMonth(YearMonth.of(2026, 12))
            assertEquals(november, vm.awaitState { it.loaded }.month)
            vm.setMonth(YearMonth.of(2027, 1))
            assertEquals(november, vm.awaitState { it.loaded }.month)
            vm.setMonth(YearMonth.of(2026, 9))
            assertEquals(YearMonth.of(2026, 9), vm.awaitState { it.month.month.value == 9 && it.loaded }.month)
        }

    @Test
    fun twoQuickStepsBackGoTwoMonthsBeforeAnyDataArrives() =
        runBlocking {
            val vm = viewModel()
            vm.previousMonth()
            vm.previousMonth()
            assertEquals(YearMonth.of(2026, 9), vm.awaitState { it.month == YearMonth.of(2026, 9) }.month)
            vm.nextMonth()
            vm.nextMonth()
            vm.nextMonth()
            // The third step is past the current month and goes nowhere.
            assertEquals(november, vm.awaitState { it.month == november && it.loaded }.month)
        }

    @Test
    fun deletingAnItemOnTheSelectedDayUpdatesTheGridAndUndoRestoresIt() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(9, 0), "to delete")
            repo.addCheckin(today, LocalTime.of(10, 0), 4)
            val vm = viewModel()
            val before = vm.awaitState { it.selectedItems.size == 2 }
            assertEquals(1, before.day(today).entryCount)

            vm.delete(before.selectedItems.first { it is DayItem.EntryItem }).join()
            val after = vm.awaitState { it.selectedItems.size == 1 }
            assertEquals(0, after.day(today).entryCount)
            assertEquals(4, after.day(today).moodLevel)
            val pending = vm.pendingDeletions.value
            assertEquals(1, pending.size)
            assertTrue(pending.single() is DeletedItem.Entry)

            vm.undoDelete(pending.single()).join()
            val restored = vm.awaitState { it.selectedItems.size == 2 }
            assertEquals(1, restored.day(today).entryCount)
            assertEquals(listOf("e1", "c1"), restored.selectedItems.map { it.key })
            assertTrue(vm.pendingDeletions.value.isEmpty())
        }

    @Test
    fun dismissingADeletionDropsItsUndo() =
        runBlocking {
            repo.addCheckin(today, LocalTime.of(10, 0), 4)
            val vm = viewModel()
            vm.delete(vm.awaitState { it.selectedItems.size == 1 }.selectedItems.single()).join()
            vm.dismissDelete(vm.pendingDeletions.value.single())
            assertTrue(vm.pendingDeletions.value.isEmpty())
            assertTrue(vm.awaitState { it.selectedItems.isEmpty() }.selectedItems.isEmpty())
        }

    @Test
    fun todayMovesOnAtMidnight() =
        runBlocking {
            val testClock = TestClock(dispatcher.scheduler, Instant.parse("2026-11-23T20:00:00Z"))
            val vm = CalendarViewModel(repo, testClock, order, DayOfWeek.MONDAY)
            val job = scope.launch { vm.state.collect {} }
            assertEquals(today, vm.awaitState { it.loaded }.today)

            dispatcher.scheduler.advanceTimeBy(5.hours.inWholeMilliseconds)
            dispatcher.scheduler.runCurrent()

            assertEquals(today.plusDays(1), vm.awaitState { it.today == today.plusDays(1) }.today)
            // A day that was in the future is now selectable.
            vm.select(today.plusDays(1))
            assertEquals(today.plusDays(1), vm.awaitState { it.selected == today.plusDays(1) }.selected)
            job.cancel()
        }
}
