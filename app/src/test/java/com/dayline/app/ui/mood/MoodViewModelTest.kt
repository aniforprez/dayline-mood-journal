package com.dayline.app.ui.mood

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
class MoodViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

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

    private fun viewModel(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY) = MoodViewModel(repo, clock, firstDayOfWeek)

    private suspend fun MoodViewModel.awaitState(predicate: (MoodUi) -> Boolean): MoodUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last state: ${state.value}")
        }

    private fun MoodUi.mood(date: LocalDate): Int? = days.single { it.first == date }.second

    @Test
    fun anEmptyMonthHasEveryDayWithNoMoodAndNothingBreaks() =
        runBlocking {
            val ui = viewModel().awaitState { it.loaded }
            assertEquals(november, ui.month)
            assertEquals((1..30).map { november.atDay(it) }, ui.days.map { it.first })
            assertTrue(ui.days.all { it.second == null })
            assertEquals(List(30) { null }, ui.trend)
            assertTrue(ui.selectedCheckins.isEmpty())
            assertNull(ui.selectedMood)
        }

    private fun februaryOf(year: Int): MoodUi =
        runBlocking {
            val february = Clock.fixed(Instant.parse("$year-02-15T12:00:00Z"), ZoneOffset.UTC)
            MoodViewModel(repo, february, DayOfWeek.MONDAY).awaitState { it.loaded }
        }

    @Test
    fun februaryHas28DaysInAnOrdinaryYear() {
        val ui = februaryOf(2026)
        assertEquals(YearMonth.of(2026, 2), ui.month)
        assertEquals(28, ui.trend.size)
        assertEquals(28, ui.days.size)
        assertEquals(LocalDate.of(2026, 2, 28), ui.days.last().first)
        // 1 February 2026 is a Sunday: six empty cells, 28 days, one more empty cell make five rows of seven.
        assertEquals(5, ui.weeks.size)
        val dates = ui.weeks.flatten().filterNotNull()
        assertEquals(LocalDate.of(2026, 2, 28), dates.last())
    }

    @Test
    fun februaryHas29DaysInALeapYear() {
        val ui = februaryOf(2028)
        assertEquals(YearMonth.of(2028, 2), ui.month)
        assertEquals(29, ui.trend.size)
        assertEquals(LocalDate.of(2028, 2, 29), ui.days.last().first)
        val dates = ui.weeks.flatten().filterNotNull()
        assertEquals(LocalDate.of(2028, 2, 29), dates.last())
        assertEquals(29, dates.size)
    }

    @Test
    fun theTrendIsTheOrderedLevelsOfTheMonth() =
        runBlocking {
            repo.addCheckin(LocalDate.of(2026, 11, 1), LocalTime.of(9, 0), 2)
            repo.addCheckin(LocalDate.of(2026, 11, 3), LocalTime.of(9, 0), 5)
            repo.setDayMood(LocalDate.of(2026, 11, 4), 1)

            val ui = viewModel().awaitState { it.trend.count { level -> level != null } == 3 }

            assertEquals(30, ui.trend.size)
            assertEquals(listOf(2, null, 5, 1), ui.trend.take(4))
            assertTrue(ui.trend.drop(4).all { it == null })
            assertEquals(ui.days.map { it.second }, ui.trend)
        }

    @Test
    fun anExplicitDayMoodWinsOverCheckinsAndOtherwiseTheLatestCheckinDoes() =
        runBlocking {
            val latest = LocalDate.of(2026, 11, 10)
            repo.addCheckin(latest, LocalTime.of(18, 0), 4)
            repo.addCheckin(latest, LocalTime.of(8, 0), 2)
            val explicit = LocalDate.of(2026, 11, 11)
            repo.addCheckin(explicit, LocalTime.of(8, 0), 4)
            repo.setDayMood(explicit, 1)

            val ui = viewModel().awaitState { it.mood(latest) != null && it.mood(explicit) != null }

            assertEquals(4, ui.mood(latest))
            assertEquals(1, ui.mood(explicit))
            assertNull(ui.mood(LocalDate.of(2026, 11, 12)))
        }

    @Test
    fun todayIsSelectedAtFirstWithItsMoodAndCheckinsInTimeOrder() =
        runBlocking {
            repo.addCheckin(today, LocalTime.of(18, 30), 2)
            repo.addCheckin(today, LocalTime.of(8, 15), 4)
            repo.addCheckin(today.minusDays(1), LocalTime.of(9, 0), 5)

            val ui = viewModel().awaitState { it.selectedCheckins.size == 2 }

            assertEquals(today, ui.selected)
            assertEquals(listOf(4, 2), ui.selectedCheckins.map { it.level })
            assertEquals(listOf(LocalTime.of(8, 15), LocalTime.of(18, 30)), ui.selectedCheckins.map { it.time })
            // From the latest check-in, not set by the user.
            assertEquals(2, ui.selectedMood)
            assertFalse(ui.selectedIsExplicit)
        }

    @Test
    fun aSelectedDayWithAnExplicitMoodSaysSo() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            repo.addCheckin(day, LocalTime.of(9, 0), 4)
            repo.setDayMood(day, 1)
            val vm = viewModel()

            vm.select(day)
            val ui = vm.awaitState { it.selected == day && it.selectedMood == 1 }

            assertTrue(ui.selectedIsExplicit)
            assertEquals(listOf(4), ui.selectedCheckins.map { it.level })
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
    fun changingTheMonthRequeriesAndDropsTheSelection() =
        runBlocking {
            val october = YearMonth.of(2026, 10)
            repo.addCheckin(LocalDate.of(2026, 10, 5), LocalTime.of(9, 0), 5)
            repo.addCheckin(today, LocalTime.of(9, 0), 3)
            val vm = viewModel()
            vm.awaitState { it.loaded && it.mood(today) == 3 }

            vm.setMonth(october)
            val ui = vm.awaitState { it.month == october && it.loaded }

            assertEquals(5, ui.mood(LocalDate.of(2026, 10, 5)))
            assertEquals(31, ui.trend.size)
            assertNull(ui.selected)
            assertTrue(ui.selectedCheckins.isEmpty())
        }

    @Test
    fun theShownMonthUpdatesWhenTheDataChanges() =
        runBlocking {
            val day = LocalDate.of(2026, 11, 10)
            val vm = viewModel()
            assertNull(vm.awaitState { it.loaded }.mood(day))

            repo.addCheckin(day, LocalTime.of(9, 0), 3)
            assertEquals(3, vm.awaitState { it.mood(day) == 3 }.mood(day))

            repo.setDayMood(day, 5)
            assertEquals(5, vm.awaitState { it.mood(day) == 5 }.mood(day))

            repo.clearDayMood(day)
            assertEquals(3, vm.awaitState { it.mood(day) == 3 }.mood(day))
        }

    @Test
    fun theSelectedDayUpdatesWhenACheckinIsAdded() =
        runBlocking {
            val vm = viewModel()
            vm.awaitState { it.loaded }

            repo.addCheckin(today, LocalTime.of(9, 0), 4)
            val ui = vm.awaitState { it.selectedCheckins.size == 1 }

            assertEquals(4, ui.selectedMood)
        }

    @Test
    fun setMonthNeverGoesPastTheCurrentMonth() =
        runBlocking {
            val vm = viewModel()
            vm.setMonth(YearMonth.of(2027, 1))
            assertEquals(november, vm.awaitState { it.loaded }.month)
            vm.setMonth(YearMonth.of(2026, 9))
            assertEquals(YearMonth.of(2026, 9), vm.awaitState { it.month.monthValue == 9 && it.loaded }.month)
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
    fun theWeekStartsOnTheInjectedFirstDay() =
        runBlocking {
            val monday = viewModel(DayOfWeek.MONDAY).awaitState { it.loaded }
            // 1 November 2026 is a Sunday: six empty cells, then the 1st; six weeks in all.
            assertEquals(6, monday.weeks.size)
            assertEquals(List(6) { null }, monday.weeks[0].take(6))
            assertEquals(november.atDay(1), monday.weeks[0][6])
            val sunday = viewModel(DayOfWeek.SUNDAY).awaitState { it.loaded }
            assertEquals(5, sunday.weeks.size)
            assertEquals(november.atDay(1), sunday.weeks[0][0])
            assertTrue(sunday.weeks.all { it.size == 7 })
        }

    @Test
    fun todayMovesOnAtMidnight() =
        runBlocking {
            val testClock = TestClock(dispatcher.scheduler, Instant.parse("2026-11-23T20:00:00Z"))
            val vm = MoodViewModel(repo, testClock, DayOfWeek.MONDAY)
            val job = scope.launch { vm.state.collect {} }
            assertEquals(today, vm.awaitState { it.loaded }.today)

            dispatcher.scheduler.advanceTimeBy(5.hours.inWholeMilliseconds)
            dispatcher.scheduler.runCurrent()

            assertEquals(today.plusDays(1), vm.awaitState { it.today == today.plusDays(1) }.today)
            job.cancel()
        }
}
