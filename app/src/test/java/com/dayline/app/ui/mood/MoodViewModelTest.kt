package com.dayline.app.ui.mood

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Periods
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
        main.track(MoodViewModel(repo, clock, firstDayOfWeek))

    private suspend fun MoodViewModel.awaitState(predicate: (MoodUi) -> Boolean): MoodUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last state: ${state.value}")
        }

    private val MoodUi.trend get() = (body as MoodBody.Trend)

    private val MoodUi.year get() = (body as MoodBody.Year)

    private fun MoodUi.mood(date: LocalDate): Int? = trend.levels[trend.dates.indexOf(date)]

    @Test
    fun opensOnTheMonthWithEveryDayAndNothingRecorded() =
        runBlocking {
            val ui = viewModel().awaitState { it.loaded }
            assertEquals(Granularity.MONTH, ui.period.granularity)
            assertEquals((1..30).map { LocalDate.of(2026, 11, it) }, ui.trend.dates)
            assertEquals(List(30) { null }, ui.trend.levels)
            assertEquals(0, ui.recorded)
            assertEquals(0, ui.run)
            assertEquals(listOf(0, 0, 0, 0, 0), ui.mix)
        }

    @Test
    fun recordedCountsDaysWithAMoodOutOfTheDaysUpToAndIncludingToday() =
        runBlocking {
            repo.addCheckin(LocalDate.of(2026, 11, 1), LocalTime.of(9, 0), 2)
            repo.setDayMood(LocalDate.of(2026, 11, 4), 1)
            // Two check-ins on one day are still one day.
            repo.addCheckin(LocalDate.of(2026, 11, 5), LocalTime.of(9, 0), 3)
            repo.addCheckin(LocalDate.of(2026, 11, 5), LocalTime.of(19, 0), 4)

            val ui = viewModel().awaitState { it.recorded == 3 }

            assertEquals(23, ui.counted)
            assertEquals(listOf(2, null, null, 1, 4), ui.trend.levels.take(5))
            // Mixes are counts of days by their day mood, never averages.
            assertEquals(listOf(1, 1, 0, 1, 0), ui.mix)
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
    fun theRunEndsTodayOrYesterdayAndLooksBackBeyondTheShownPeriod() =
        runBlocking {
            // Three days in a row ending yesterday, across the month boundary.
            listOf(
                LocalDate.of(2026, 10, 31),
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 22),
                LocalDate.of(2026, 11, 21),
            ).forEach { repo.setDayMood(it, 3) }
            val vm = viewModel()

            assertEquals(2, vm.awaitState { it.recorded == 3 }.run)
            repo.setDayMood(today, 4)
            assertEquals(3, vm.awaitState { it.run == 3 }.run)
            // The run is about today, whichever period is shown.
            vm.previous()
            assertEquals(3, vm.awaitState { it.period.start.monthValue == 10 && it.loaded }.run)
        }

    @Test
    fun theWeekShowsSevenDaysFromTheFirstDayOfTheWeekAndDaysAfterTodayHaveNoMood() =
        runBlocking {
            repo.setDayMood(LocalDate.of(2026, 11, 22), 5)
            repo.setDayMood(today, 2)
            val vm = viewModel(DayOfWeek.MONDAY)
            vm.setGranularity(Granularity.WEEK)

            val ui = vm.awaitState { it.period.granularity == Granularity.WEEK && it.recorded == 1 }

            assertEquals((23..29).map { LocalDate.of(2026, 11, it) }, ui.trend.dates)
            assertEquals(listOf(2, null, null, null, null, null, null), ui.trend.levels)
            assertEquals(1, ui.counted)
            val sunday = viewModel(DayOfWeek.SUNDAY)
            sunday.setGranularity(Granularity.WEEK)
            val sundayWeek = sunday.awaitState { it.period.granularity == Granularity.WEEK }
            assertEquals(LocalDate.of(2026, 11, 22), sundayWeek.period.start)
        }

    @Test
    fun theYearHoldsTheLevelOfEveryDayWithAMoodAndNothingFromOtherYears() =
        runBlocking {
            repo.setDayMood(LocalDate.of(2026, 1, 1), 5)
            repo.addCheckin(LocalDate.of(2026, 6, 15), LocalTime.of(9, 0), 2)
            repo.setDayMood(LocalDate.of(2025, 12, 31), 3)
            val vm = viewModel()
            vm.setGranularity(Granularity.YEAR)

            val ui = vm.awaitState { it.period.granularity == Granularity.YEAR && it.recorded == 2 }

            assertEquals(mapOf(LocalDate.of(2026, 1, 1) to 5, LocalDate.of(2026, 6, 15) to 2), ui.year.levels)
            assertEquals(327, ui.counted)
            assertEquals(24, ui.year.rows.size)
            assertEquals(listOf(0, 1, 0, 0, 1), ui.mix)
        }

    @Test
    fun steppingBackRequeriesThatPeriod() =
        runBlocking {
            repo.addCheckin(LocalDate.of(2026, 10, 5), LocalTime.of(9, 0), 5)
            repo.addCheckin(today, LocalTime.of(9, 0), 3)
            val vm = viewModel()
            vm.awaitState { it.loaded && it.recorded == 1 }

            vm.previous()
            val ui = vm.awaitState { it.period.start.monthValue == 10 && it.loaded }

            assertEquals(5, ui.mood(LocalDate.of(2026, 10, 5)))
            assertEquals(31, ui.trend.levels.size)
            // A past month counts all its days.
            assertEquals(31, ui.counted)
            assertEquals(1, ui.recorded)
            assertTrue(ui.canGoNext)
        }

    @Test
    fun theShownPeriodUpdatesWhenTheDataChanges() =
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
    fun twoQuickStepsBackGoTwoMonthsBeforeAnyDataArrivesAndNextStopsAtThisMonth() =
        runBlocking {
            val vm = viewModel()
            vm.previous()
            vm.previous()
            val september = vm.awaitState { it.period.start.monthValue == 9 }
            assertEquals(9, september.period.start.monthValue)
            vm.next()
            vm.next()
            vm.next()
            val thisMonth = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY)
            val ui = vm.awaitState { it.period == thisMonth && it.loaded }
            assertFalse(ui.canGoNext)
        }

    @Test
    fun todayMovesOnAtMidnight() =
        runBlocking {
            val testClock = TestClock(dispatcher.scheduler, Instant.parse("2026-11-23T20:00:00Z"))
            val vm = main.track(MoodViewModel(repo, testClock, DayOfWeek.MONDAY))
            val job = scope.launch { vm.state.collect {} }
            assertEquals(today, vm.awaitState { it.loaded }.today)

            dispatcher.scheduler.advanceTimeBy(5.hours.inWholeMilliseconds)
            dispatcher.scheduler.runCurrent()

            assertEquals(today.plusDays(1), vm.awaitState { it.today == today.plusDays(1) }.today)
            job.cancel()
        }
}
