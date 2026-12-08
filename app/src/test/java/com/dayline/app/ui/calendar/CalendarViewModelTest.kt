package com.dayline.app.ui.calendar

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.yearRows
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

    @get:Rule
    val main = MainDispatcherRule(dispatcher)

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

    private fun viewModel(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY) =
        main.track(CalendarViewModel(repo, clock, order, firstDayOfWeek))

    private suspend fun CalendarViewModel.awaitState(predicate: (CalendarUi) -> Boolean): CalendarUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last state: ${state.value}")
        }

    private val CalendarUi.monthBody get() = body as CalendarBody.Month

    private val CalendarUi.weeks get() = monthBody.weeks

    private val CalendarUi.selected get() = (body as? CalendarBody.Month)?.selected

    private val CalendarUi.selectedItems get() = (body as? CalendarBody.Month)?.items.orEmpty()

    private val CalendarUi.month get() = YearMonth.from(period.start)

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
    fun aDayWithTwoEntriesHasTwoAndMoodDoesNotCount() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            repo.addEntry(day, LocalTime.of(9, 0), "one")
            repo.addEntry(day, LocalTime.of(10, 0), "two")
            repo.addCheckin(day, LocalTime.of(8, 0), 2)
            repo.setDayMood(LocalDate.of(2026, 11, 11), 1)

            val ui = viewModel().awaitState { it.loaded && it.day(day).entryCount == 2 }

            assertEquals(2, ui.day(day).entryCount)
            // A day with only a mood has no entries: the Calendar is the journal.
            assertEquals(0, ui.day(LocalDate.of(2026, 11, 11)).entryCount)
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
    fun showingADayInAnotherMonthMovesTheMonthAndSelectsItWithItsItems() =
        runBlocking {
            val lastOfOctober = LocalDate.of(2026, 10, 31)
            repo.addEntry(lastOfOctober, LocalTime.of(9, 0), "october")
            val vm = viewModel()
            vm.awaitState { it.loaded }
            val seen = java.util.concurrent.CopyOnWriteArrayList<CalendarUi>()
            val job = scope.launch { vm.state.collect { seen += it } }

            vm.showDay(lastOfOctober)
            val ui = vm.awaitState { it.month == YearMonth.of(2026, 10) && it.selected == lastOfOctober }
            job.cancel()

            assertEquals(listOf("e1"), ui.selectedItems.map { it.key })
            // Never the old month with nothing selected, or the new day against the old month's data.
            assertTrue(seen.drop(1).none { it.month == november && it.selected != today })
        }

    private fun CalendarUi.neighbourKeys(date: LocalDate) =
        (body as? CalendarBody.Month)?.neighbours?.get(date)?.map {
            it.key
        }

    @Test
    fun theDaysBesideTheSelectedOneAreLoadedAndNothingAfterToday() =
        runBlocking {
            repo.addEntry(today.minusDays(1), LocalTime.of(9, 0), "yesterday")
            repo.addCheckin(today.minusDays(1), LocalTime.of(10, 0), 3)
            val vm = viewModel()

            val ui = vm.awaitState { it.neighbourKeys(today.minusDays(1))?.size == 2 }

            assertEquals(listOf("e1", "c1"), ui.neighbourKeys(today.minusDays(1)))
            assertNull(ui.neighbourKeys(today.plusDays(1)))
        }

    @Test
    fun aDayChangeWithinTheMonthIsOneStateWithBothNeighboursAlreadyThere() =
        runBlocking {
            listOf(9, 10, 11, 12).forEach { repo.addEntry(november.atDay(it), LocalTime.of(9, 0), "d$it") }
            val vm = viewModel()
            vm.showDay(november.atDay(10))
            vm.awaitState { it.selected == november.atDay(10) && it.neighbourKeys(november.atDay(9)) != null }
            val seen = java.util.concurrent.CopyOnWriteArrayList<CalendarUi>()
            val job = scope.launch { vm.state.collect { seen += it } }
            seen.clear() // The replayed current state.

            vm.select(november.atDay(11))
            vm.awaitState { it.selected == november.atDay(11) }
            withContext(Dispatchers.Default) { kotlinx.coroutines.delay(500) }
            job.cancel()

            assertEquals(1, seen.size)
            assertEquals(listOf("e2"), seen.single().neighbourKeys(november.atDay(10)))
            assertEquals(listOf("e4"), seen.single().neighbourKeys(november.atDay(12)))
        }

    @Test
    fun theNeighboursOfTheFirstOfAMonthIncludeTheLastOfTheMonthBefore() =
        runBlocking {
            val lastOfOctober = LocalDate.of(2026, 10, 31)
            repo.addEntry(lastOfOctober, LocalTime.of(9, 0), "october")
            repo.addEntry(LocalDate.of(2026, 11, 2), LocalTime.of(9, 0), "second")
            val vm = viewModel()
            vm.showDay(november.atDay(1))

            val ui = vm.awaitState { it.selected == november.atDay(1) && it.neighbourKeys(lastOfOctober) != null }

            assertEquals(listOf("e1"), ui.neighbourKeys(lastOfOctober))
            assertEquals(listOf("e2"), ui.neighbourKeys(november.atDay(2)))
        }

    @Test
    fun showingADayAfterTodayShowsTodayInstead() =
        runBlocking {
            val vm = viewModel()
            vm.awaitState { it.loaded }
            vm.previous()
            vm.awaitState { it.month == YearMonth.of(2026, 10) && it.loaded }

            vm.showDay(today.plusDays(3))

            assertEquals(today, vm.awaitState { it.month == november && it.loaded }.selected)
        }

    @Test
    fun showingTodayFromAnotherWeekMovesTheWeekAndKeepsTodayChosenForTheMonth() =
        runBlocking {
            val vm = viewModel()
            vm.setGranularity(Granularity.WEEK)
            vm.previous()
            vm.awaitState { it.period.start == LocalDate.of(2026, 11, 16) && it.loaded }

            vm.showDay(today)
            val week = vm.awaitState { it.period.start == LocalDate.of(2026, 11, 23) && it.loaded }
            assertEquals(Granularity.WEEK, week.period.granularity)

            vm.setGranularity(Granularity.MONTH)
            val month = vm.awaitState { it.body is CalendarBody.Month && it.month == november && it.loaded }
            assertEquals(today, month.selected)
        }

    @Test
    fun changingTheMonthRequeriesAndDropsASelectionOutsideIt() =
        runBlocking {
            val october = YearMonth.of(2026, 10)
            repo.addEntry(LocalDate.of(2026, 10, 5), LocalTime.of(9, 0), "october")
            repo.addEntry(today, LocalTime.of(9, 0), "november")
            val vm = viewModel()
            vm.awaitState { it.loaded && it.day(today).entryCount == 1 }

            vm.previous()
            val ui = vm.awaitState { it.month == october && it.loaded }

            assertEquals(1, ui.day(LocalDate.of(2026, 10, 5)).entryCount)
            assertEquals(31, ui.days.size)
            assertNull(ui.selected)
            assertTrue(ui.selectedItems.isEmpty())

            vm.next()
            // The selected day is kept, so coming back to its month shows it again.
            assertEquals(today, vm.awaitState { it.month == november && it.loaded }.selected)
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

            repo.addEntry(day, LocalTime.of(10, 0), "another")
            assertEquals(2, vm.awaitState { it.day(day).entryCount == 2 }.day(day).entryCount)
        }

    @Test
    fun theUiReportsTodayForDisablingFutureDays() =
        runBlocking {
            assertEquals(today, viewModel().awaitState { it.loaded }.today)
        }

    @Test
    fun twoQuickStepsBackGoTwoMonthsBeforeAnyDataArrives() =
        runBlocking {
            val vm = viewModel()
            vm.previous()
            vm.previous()
            assertEquals(YearMonth.of(2026, 9), vm.awaitState { it.month == YearMonth.of(2026, 9) }.month)
            vm.next()
            vm.next()
            vm.next()
            // The third step is past the current month and goes nowhere.
            val ui = vm.awaitState { it.month == november && it.loaded }
            assertFalse(ui.canGoNext)
        }

    @Test
    fun daysWrittenAndEntriesCountOnlyUpToToday() =
        runBlocking {
            repo.addEntry(LocalDate.of(2026, 11, 2), LocalTime.of(9, 0), "a")
            repo.addEntry(LocalDate.of(2026, 11, 2), LocalTime.of(10, 0), "b")
            repo.addEntry(LocalDate.of(2026, 11, 9), LocalTime.of(9, 0), "c")
            // A check-in alone is not a day written.
            repo.addCheckin(LocalDate.of(2026, 11, 10), LocalTime.of(9, 0), 3)

            val ui = viewModel().awaitState { it.entryCount == 3 }

            assertEquals(2, ui.daysWritten)
            assertEquals(23, ui.daysCounted)
        }

    @Test
    fun theWeekListsEachDaysEntriesWithTheirFirstLine() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(9, 5), "Coffee and a quiet start.\nSecond line")
            repo.addEntry(today, LocalTime.of(13, 0), "Lunch with the team.")
            repo.addEntry(today.minusDays(1), LocalTime.of(8, 0), "last week")
            val vm = viewModel()
            vm.setGranularity(Granularity.WEEK)

            val ui = vm.awaitState { it.period.granularity == Granularity.WEEK && it.entryCount == 2 }

            val week = ui.body as CalendarBody.Week
            assertEquals((23..29).map { LocalDate.of(2026, 11, it) }, week.days.map { it.date })
            val expected =
                listOf(
                    LocalTime.of(9, 5) to "Coffee and a quiet start.",
                    LocalTime.of(13, 0) to "Lunch with the team.",
                )
            val first = week.days.first().entries
            assertEquals(expected, first.map { it.time to it.firstLine })
            assertTrue(week.days.drop(1).all { it.entries.isEmpty() })
            assertEquals(1, ui.daysWritten)
            assertEquals(1, ui.daysCounted)
        }

    @Test
    fun theWeekAndTheYearRowsStartOnTheChosenDay() =
        runBlocking {
            val vm = viewModel(DayOfWeek.SUNDAY)
            vm.setGranularity(Granularity.WEEK)
            val week = vm.awaitState { it.period.granularity == Granularity.WEEK }.body as CalendarBody.Week
            assertEquals((22..28).map { LocalDate.of(2026, 11, it) }, week.days.map { it.date })

            vm.setGranularity(Granularity.YEAR)
            val year = vm.awaitState { it.period.granularity == Granularity.YEAR }.body as CalendarBody.Year
            assertEquals(yearRows(2026, DayOfWeek.SUNDAY, today), year.rows)
        }

    @Test
    fun theYearCountsEntriesPerDayForShading() =
        runBlocking {
            repo.addEntry(LocalDate.of(2026, 3, 3), LocalTime.of(9, 0), "a")
            repo.addEntry(LocalDate.of(2026, 3, 3), LocalTime.of(10, 0), "b")
            repo.addEntry(LocalDate.of(2026, 9, 1), LocalTime.of(10, 0), "c")
            val vm = viewModel()
            vm.setGranularity(Granularity.YEAR)

            val ui = vm.awaitState { it.period.granularity == Granularity.YEAR && it.entryCount == 3 }

            val year = ui.body as CalendarBody.Year
            assertEquals(mapOf(LocalDate.of(2026, 3, 3) to 2, LocalDate.of(2026, 9, 1) to 1), year.counts)
            assertEquals(2, ui.daysWritten)
            assertEquals(327, ui.daysCounted)
        }

    @Test
    fun checkinsShowOnTheTimelineUnlessTheSwitchIsOff() =
        runBlocking {
            repo.addEntry(today, LocalTime.of(9, 0), "entry")
            repo.addCheckin(today, LocalTime.of(10, 0), 4)
            val on = viewModel().awaitState { it.selectedItems.isNotEmpty() && it.entryCount == 1 }
            assertEquals(listOf("e1", "c1"), on.selectedItems.map { it.key })

            val off = main.track(CalendarViewModel(repo, clock, order, DayOfWeek.MONDAY, showCheckins = false))
            assertEquals(listOf("e1"), off.awaitState { it.selectedItems.isNotEmpty() }.selectedItems.map { it.key })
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
            val vm = main.track(CalendarViewModel(repo, testClock, order, DayOfWeek.MONDAY))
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
