package com.dayline.app.ui.common

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.calendar.CalendarViewModel
import com.dayline.app.ui.mood.MoodViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

/**
 * "One range query per period": loading Week, Month or Year on Mood or on the Calendar runs exactly one
 * `BETWEEN` query on each of the three tables for the period's own range, counted from the SQL Room runs. (Mood's
 * run of days reads the history in a read of its own; it is checked apart, and is never a per-period query.)
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PeriodRangeQueryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private val queries = CopyOnWriteArrayList<Pair<String, List<Any?>>>()
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 11, 23)
    private val executor = Executors.newSingleThreadExecutor()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback({ sql, args -> queries += sql to args.toList() }, executor)
                .build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
        executor.shutdown()
        Dispatchers.resetMain()
    }

    private suspend fun seed() {
        repo.addEntry(today, LocalTime.of(9, 0), "today")
        repo.addCheckin(today, LocalTime.of(10, 0), 4)
        repo.setDayMood(today.minusDays(1), 3)
    }

    private suspend fun <T> StateFlow<T>.awaitLoaded(predicate: (T) -> Boolean): T =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { first(predicate) } ?: error("Timed out; last state: $value")
        }

    /** How many `BETWEEN` queries on [table] asked for exactly [start]..[end]. */
    private fun rangeQueries(
        table: String,
        start: LocalDate,
        end: LocalDate,
    ): Int {
        val range = listOf<Any?>(start.toEpochDay(), end.toEpochDay())
        return queries.count { (sql, args) -> "FROM $table " in sql && "BETWEEN" in sql && args == range }
    }

    private suspend fun assertOneQueryPerTable(period: Period) {
        // Give any repeated read time to show up before counting.
        withContext(Dispatchers.Default) { delay(400) }
        listOf("entries", "mood_checkins", "day_moods").forEach {
            assertEquals("$it for ${period.granularity}", 1, rangeQueries(it, period.start, period.end))
        }
    }

    private fun periodOf(granularity: Granularity) = Periods.containing(today, granularity, DayOfWeek.MONDAY)

    @Test
    fun moodRunsOneRangeQueryPerTableForWeekMonthAndYear() =
        runBlocking {
            seed()
            val vm = MoodViewModel(repo, clock, DayOfWeek.MONDAY)
            for (granularity in listOf(Granularity.MONTH, Granularity.WEEK, Granularity.YEAR)) {
                vm.setGranularity(granularity)
                vm.state.awaitLoaded { it.period.granularity == granularity && it.loaded }
                assertOneQueryPerTable(periodOf(granularity))
            }
            // The run of days reads from the start of the history to today once, on its own.
            val history = LocalDate.ofEpochDay(0)
            assertEquals(1, rangeQueries("mood_checkins", history, today))
            assertEquals(1, rangeQueries("day_moods", history, today))
        }

    @Test
    fun calendarRunsOneRangeQueryPerTableForWeekMonthAndYear() =
        runBlocking {
            seed()
            val vm = CalendarViewModel(repo, clock, firstDayOfWeek = DayOfWeek.MONDAY)
            for (granularity in listOf(Granularity.MONTH, Granularity.WEEK, Granularity.YEAR)) {
                vm.setGranularity(granularity)
                vm.state.awaitLoaded { it.period.granularity == granularity && it.loaded }
                assertOneQueryPerTable(periodOf(granularity))
            }
        }

    @Test
    fun steppingBackRunsOneMoreRangeQueryPerTableForThatPeriodOnly() =
        runBlocking {
            seed()
            val vm = CalendarViewModel(repo, clock, firstDayOfWeek = DayOfWeek.MONDAY)
            vm.state.awaitLoaded { it.loaded }
            vm.previous()
            val october = Periods.previous(periodOf(Granularity.MONTH), DayOfWeek.MONDAY)
            vm.state.awaitLoaded { it.period == october && it.loaded }
            assertOneQueryPerTable(periodOf(Granularity.MONTH))
            assertOneQueryPerTable(october)
        }
}
