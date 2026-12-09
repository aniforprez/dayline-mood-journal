package com.dayline.app.ui.home

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** A clock driven by the test scheduler's virtual time. Counts how often it is read. */
private class TestClock(
    private val scheduler: TestCoroutineScheduler,
    private val start: Instant,
    @Volatile var zoneId: ZoneId = ZoneOffset.UTC,
) : Clock() {
    @Volatile
    var reads = 0
        private set

    override fun getZone(): ZoneId = zoneId

    override fun withZone(zone: ZoneId): Clock = error("not used")

    override fun instant(): Instant {
        reads++
        return start.plusMillis(scheduler.currentTime)
    }
}

/**
 * These tests use `runBlocking` and move virtual time by hand: Room answers on its own threads, and
 * `runTest` would race the midnight ticker's virtual time ahead while it waits for them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val main = MainDispatcherRule(dispatcher)

    private val scope = CoroutineScope(dispatcher + SupervisorJob())
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val monday = LocalDate.of(2026, 11, 23)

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

    /** 20:00 UTC on [day] (a Monday unless told otherwise); four hours before midnight. */
    private fun clock(
        zone: ZoneId = ZoneOffset.UTC,
        day: LocalDate = monday,
    ) = TestClock(dispatcher.scheduler, day.atTime(20, 0).toInstant(ZoneOffset.UTC), zone)

    private fun advance(by: Duration) {
        dispatcher.scheduler.advanceTimeBy(by.inWholeMilliseconds)
        dispatcher.scheduler.runCurrent()
    }

    private fun collect(vm: HomeViewModel): Job = scope.launch { vm.state.collect {} }

    private suspend fun HomeViewModel.awaitState(predicate: (HomeUi) -> Boolean): HomeUi =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first(predicate) } ?: error("Timed out; last state: ${state.value}")
        }

    @Test
    fun emptyRepositoryYieldsTheCurrentWeekWithTheDaysAfterTodayMarkedFuture() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock(), firstDay = flowOf(DayOfWeek.MONDAY)))
            val ui = vm.awaitState { it.loaded }
            assertEquals(monday, ui.todayDate)
            assertEquals((0..6L).map { monday.plusDays(it) }, ui.week.map { it.date })
            assertEquals(listOf(false) + List(6) { true }, ui.week.map { it.isFuture })
            assertTrue(ui.week.all { it.entryCount == 0 && it.moodLevel == null && !it.isExplicit })
            assertTrue(ui.items.isEmpty())
        }

    @Test
    fun withAMondayStartAndTodayAWednesdayTheStripRunsMondayToSundayWithThursdayOnwardsFuture() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday), firstDay = flowOf(DayOfWeek.MONDAY)))
            val ui = vm.awaitState { it.loaded }
            assertEquals((0..6L).map { monday.plusDays(it) }, ui.week.map { it.date })
            assertEquals(
                listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
                listOf(ui.week.first(), ui.week.last()).map {
                    it.date.dayOfWeek
                },
            )
            assertEquals(listOf(false, false, false, true, true, true, true), ui.week.map { it.isFuture })
        }

    @Test
    fun withASundayStartAndTodayAWednesdayTheStripRunsSundayToSaturday() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday), firstDay = flowOf(DayOfWeek.SUNDAY)))
            val ui = vm.awaitState { it.loaded }
            assertEquals((-1..5L).map { monday.plusDays(it) }, ui.week.map { it.date })
            assertEquals(
                listOf(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY),
                listOf(ui.week.first(), ui.week.last()).map {
                    it.date.dayOfWeek
                },
            )
            assertEquals(listOf(false, false, false, false, true, true, true), ui.week.map { it.isFuture })
        }

    @Test
    fun theStripFollowsTheFirstDayWhileItIsShown() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val firstDay = MutableStateFlow(DayOfWeek.MONDAY)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday), firstDay = firstDay))
            collect(vm)
            val before = vm.awaitState { it.loaded }
            assertEquals(monday, before.week[0].date)
            firstDay.value = DayOfWeek.SUNDAY
            val after = vm.awaitState { it.week[0].date != monday }
            assertEquals(monday.minusDays(1), after.week[0].date)
        }

    @Test
    fun weekHasSevenDaysWithCountsAndEffectiveMoodsAndNothingFromTheFuture() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val t = LocalTime.of(8, 0)
            repo.addEntry(wednesday, LocalTime.of(13, 0), "second")
            repo.addEntry(wednesday, t, "first")
            repo.addEntry(monday.plusDays(1), t, "yesterday")
            repo.addEntry(monday, t, "first day of the week")
            repo.addEntry(monday.minusDays(1), t, "last week")
            repo.addEntry(wednesday.plusDays(1), t, "future")
            repo.addCheckin(wednesday, t, 5)
            repo.addCheckin(wednesday, LocalTime.of(9, 0), 3)
            repo.addCheckin(monday, t, 4)
            repo.addCheckin(monday.plusDays(1), t, 5)
            repo.addCheckin(wednesday.plusDays(1), t, 5)
            repo.setDayMood(monday.plusDays(1), 2)

            val vm = main.track(HomeViewModel(repo, clock(day = wednesday), firstDay = flowOf(DayOfWeek.MONDAY)))
            val ui = vm.awaitState { it.week.sumOf { day -> day.entryCount } == 4 && it.week[2].moodLevel == 3 }

            assertEquals((0..6L).map { monday.plusDays(it) }, ui.week.map { it.date })
            assertEquals(listOf(1, 1, 2, 0, 0, 0, 0), ui.week.map { it.entryCount })
            assertEquals(listOf(4, 2, 3, null, null, null, null), ui.week.map { it.moodLevel })
            assertEquals(listOf(false, true, false, false, false, false, false), ui.week.map { it.isExplicit })
            // Entries: 1 second (13:00), 2 first (8:00); check-ins: 1 at 8:00, 2 at 9:00. Today is one timeline.
            assertEquals(listOf("c1", "e2", "c2", "e1"), ui.items.map { it.key })
        }

    @Test
    fun newestFirstReversesTodaysTimelineButNotTheDayMood() =
        runBlocking {
            repo.addCheckin(monday, LocalTime.of(9, 0), 2)
            repo.addCheckin(monday, LocalTime.of(9, 0), 5) // a tie on time: the later id is the latest
            repo.addEntry(monday, LocalTime.of(8, 0), "early")
            val oldest =
                main
                    .track(HomeViewModel(repo, clock(), flowOf(TimelineOrder.OLDEST_FIRST)))
                    .awaitState { it.items.size == 3 && it.loaded }
            val newest =
                main
                    .track(HomeViewModel(repo, clock(), flowOf(TimelineOrder.NEWEST_FIRST)))
                    .awaitState { it.items.size == 3 && it.loaded }
            assertEquals(listOf("e1", "c1", "c2"), oldest.items.map { it.key })
            assertEquals(oldest.items.reversed(), newest.items)
            assertEquals(TimelineOrder.OLDEST_FIRST, oldest.order)
            assertEquals(TimelineOrder.NEWEST_FIRST, newest.order)
            assertEquals(5, oldest.week.first().moodLevel)
            assertEquals(5, newest.week.first().moodLevel)
            assertEquals(oldest.week, newest.week)
        }

    @Test
    fun theOrderFollowsTheSettingWhileItIsShown() =
        runBlocking {
            repo.addEntry(monday, LocalTime.of(8, 0), "a")
            repo.addEntry(monday, LocalTime.of(9, 0), "b")
            val order = MutableStateFlow(TimelineOrder.OLDEST_FIRST)
            val vm = main.track(HomeViewModel(repo, clock(), order))
            collect(vm)
            assertEquals(listOf("e1", "e2"), vm.awaitState { it.items.size == 2 }.items.map { it.key })
            order.value = TimelineOrder.NEWEST_FIRST
            val ui = vm.awaitState { it.order == TimelineOrder.NEWEST_FIRST && it.items.size == 2 }
            assertEquals(listOf("e2", "e1"), ui.items.map { it.key })
        }

    @Test
    fun nothingIsLoadedUntilTheOrderIsKnown() =
        runBlocking {
            repo.addEntry(monday, LocalTime.of(8, 0), "a")
            val order = MutableSharedFlow<TimelineOrder>()
            val vm = main.track(HomeViewModel(repo, clock(), order))
            collect(vm)
            delay(300)
            assertFalse(vm.state.value.loaded)
            order.emit(TimelineOrder.NEWEST_FIRST)
            assertEquals(1, vm.awaitState { it.loaded }.items.size)
        }

    @Test
    fun explicitDayMoodIsReportedAsExplicit() =
        runBlocking {
            repo.addCheckin(monday, LocalTime.of(9, 0), 5)
            repo.setDayMood(monday, 2)
            val vm = main.track(HomeViewModel(repo, clock()))
            val ui = vm.awaitState { it.week.first().moodLevel == 2 }
            assertTrue(ui.week.first().isExplicit)
        }

    @Test
    fun passingMidnightMovesTodayAndTheStripForwardWithoutRecreatingTheViewModel() =
        runBlocking {
            val sunday = monday.plusDays(6)
            val tomorrow = sunday.plusDays(1) // the next Monday: a new week
            repo.addEntry(tomorrow, LocalTime.of(1, 0), "after midnight")
            val vm = main.track(HomeViewModel(repo, clock(day = sunday), firstDay = flowOf(DayOfWeek.MONDAY)))
            collect(vm)
            val before = vm.awaitState { it.todayDate == sunday }
            assertEquals(monday, before.week.first().date)
            assertEquals(sunday, before.week.last().date)
            assertTrue(before.items.isEmpty())

            advance(4.hours + 1.seconds)

            val ui = vm.awaitState { it.todayDate == tomorrow && it.items.size == 1 }
            assertEquals((0..6L).map { tomorrow.plusDays(it) }, ui.week.map { it.date })
            assertEquals("after midnight", (ui.items.single() as DayItem.EntryItem).entry.text)
        }

    @Test
    fun resumingAfterASystemZoneChangeRereadsToday() =
        runBlocking {
            val clock = clock(ZoneOffset.UTC)
            val vm = main.track(HomeViewModel(repo, clock))
            collect(vm)
            vm.awaitState { it.todayDate == monday }

            clock.zoneId = ZoneOffset.ofHours(5) // 01:00 the next day
            vm.refreshToday()

            vm.awaitState { it.todayDate == monday.plusDays(1) }
            Unit
        }

    @Test
    fun theTickerDoesNotRunWhenNothingCollectsTheState() =
        runBlocking {
            val clock = clock()
            val vm = main.track(HomeViewModel(repo, clock))
            val afterConstruction = clock.reads
            advance(72.hours)
            assertEquals(afterConstruction, clock.reads)

            val collector = collect(vm)
            vm.awaitState { it.week.size == 7 }
            assertTrue(clock.reads > afterConstruction)
            collector.cancel()
            advance(10.seconds) // past the subscription timeout
            val afterStop = clock.reads
            advance(72.hours)
            assertEquals(afterStop, clock.reads)
        }

    @Test
    fun todayIsSelectedAtFirstAndSelectingADayShowsThatDaysTimeline() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            repo.addEntry(monday, LocalTime.of(8, 0), "first day")
            repo.addCheckin(monday, LocalTime.of(9, 0), 4)
            repo.addEntry(wednesday, LocalTime.of(8, 0), "today")
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday)))
            collect(vm)
            val first = vm.awaitState { it.loaded && it.items.size == 1 }
            assertEquals(wednesday, first.selectedDate)

            vm.selectDay(monday)

            val ui = vm.awaitState { it.selectedDate == monday }
            assertEquals(listOf("e1", "c1"), ui.items.map { it.key })
            assertEquals(wednesday, ui.todayDate)
            // The strip still shows the whole week.
            assertEquals(2, ui.week.sumOf { it.entryCount })
        }

    @Test
    fun itemsByDateHoldsEachSelectableDaysTimelineAndNothingForTheFuture() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val t = LocalTime.of(8, 0)
            repo.addEntry(monday, t, "first day")
            repo.addCheckin(monday, LocalTime.of(9, 0), 4)
            repo.addEntry(wednesday, t, "today")
            repo.addEntry(wednesday.plusDays(1), t, "future")
            repo.addCheckin(wednesday.plusDays(2), t, 5)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday)))
            collect(vm)

            val ui = vm.awaitState { it.loaded && it.itemsByDate[monday]?.size == 2 }

            assertEquals(listOf(monday, monday.plusDays(1), wednesday), ui.itemsByDate.keys.sorted())
            assertEquals(listOf("e1", "c1"), ui.itemsByDate.getValue(monday).map { it.key })
            assertTrue(ui.itemsByDate.getValue(monday.plusDays(1)).isEmpty())
            assertEquals(listOf("e2"), ui.itemsByDate.getValue(wednesday).map { it.key })
            // The selected day's timeline is the same as its entry in the map.
            assertEquals(ui.itemsByDate.getValue(wednesday), ui.items)
        }

    @Test
    fun itemsByDateFollowsAnEntryOrCheckInOnADayThatIsNotSelected() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday)))
            collect(vm)
            vm.awaitState { it.loaded }

            repo.addEntry(monday, LocalTime.of(8, 0), "first day")
            val withEntry = vm.awaitState { it.itemsByDate[monday]?.size == 1 }
            assertEquals(wednesday, withEntry.selectedDate)

            repo.addCheckin(monday.plusDays(1), LocalTime.of(9, 0), 3)
            val ui = vm.awaitState { it.itemsByDate[monday.plusDays(1)]?.size == 1 }
            assertEquals(listOf("c1"), ui.itemsByDate.getValue(monday.plusDays(1)).map { it.key })
            assertTrue(ui.items.isEmpty())
        }

    @Test
    fun itemsByDateFollowsTheWeekAcrossMidnight() =
        runBlocking {
            val saturday = monday.plusDays(5)
            val sunday = monday.plusDays(6)
            val nextMonday = sunday.plusDays(1)
            repo.addEntry(monday, LocalTime.of(8, 0), "first day")
            repo.addEntry(nextMonday, LocalTime.of(1, 0), "after midnight")
            val vm = main.track(HomeViewModel(repo, clock(day = saturday), firstDay = flowOf(DayOfWeek.MONDAY)))
            collect(vm)
            val before = vm.awaitState { it.loaded && it.itemsByDate[monday]?.size == 1 }
            assertEquals((0..5L).map { monday.plusDays(it) }, before.itemsByDate.keys.sorted())

            advance(4.hours + 1.seconds) // Sunday: the same week, one more day
            val onSunday = vm.awaitState { it.todayDate == sunday }
            assertEquals((0..6L).map { monday.plusDays(it) }, onSunday.itemsByDate.keys.sorted())

            advance(24.hours) // the next Monday: a new week, only today
            val ui = vm.awaitState { it.todayDate == nextMonday && it.itemsByDate[nextMonday]?.size == 1 }
            assertEquals(listOf(nextMonday), ui.itemsByDate.keys.toList())
        }

    @Test
    fun selectingAFutureDayOrADayOutsideTheWeekIsIgnored() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday)))
            collect(vm)
            vm.awaitState { it.loaded }
            vm.selectDay(monday.plusDays(1))
            vm.awaitState { it.selectedDate == monday.plusDays(1) }

            vm.selectDay(wednesday.plusDays(1)) // tomorrow
            vm.selectDay(monday.minusDays(1)) // last week's Sunday
            vm.selectDay(wednesday.plusDays(10))
            delay(100)

            assertEquals(monday.plusDays(1), vm.state.value.selectedDate)
        }

    @Test
    fun theNowPromptShowsOnlyWhenTodayIsSelected() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val vm = main.track(HomeViewModel(repo, clock(day = wednesday)))
            collect(vm)
            assertTrue(vm.awaitState { it.loaded }.showsNowPrompt)
            vm.selectDay(monday)
            assertFalse(vm.awaitState { it.selectedDate == monday }.showsNowPrompt)
            vm.selectDay(wednesday)
            assertTrue(vm.awaitState { it.selectedDate == wednesday }.showsNowPrompt)
        }

    @Test
    fun atMidnightTodaySelectedFollowsTheNewDay() =
        runBlocking {
            val tuesday = monday.plusDays(1)
            val vm = main.track(HomeViewModel(repo, clock(day = tuesday)))
            collect(vm)
            vm.awaitState { it.loaded && it.selectedDate == tuesday }

            advance(4.hours + 1.seconds)

            val ui = vm.awaitState { it.todayDate == tuesday.plusDays(1) }
            assertEquals(tuesday.plusDays(1), ui.selectedDate)
            assertTrue(ui.showsNowPrompt)
        }

    @Test
    fun atMidnightAPastDaySelectedStaysSelected() =
        runBlocking {
            val tuesday = monday.plusDays(1)
            val vm = main.track(HomeViewModel(repo, clock(day = tuesday)))
            collect(vm)
            vm.awaitState { it.loaded }
            vm.selectDay(monday)
            vm.awaitState { it.selectedDate == monday }

            advance(4.hours + 1.seconds)

            val ui = vm.awaitState { it.todayDate == tuesday.plusDays(1) }
            assertEquals(monday, ui.selectedDate)
            assertFalse(ui.showsNowPrompt)
        }

    @Test
    fun theSelectedDayIsRestoredFromTheSavedState() =
        runBlocking {
            val wednesday = monday.plusDays(2)
            val saved = SavedStateHandle()
            val first = main.track(HomeViewModel(repo, clock(day = wednesday), savedState = saved))
            val collector = collect(first)
            first.awaitState { it.loaded }
            first.selectDay(monday)
            first.awaitState { it.selectedDate == monday }
            collector.cancel()

            val restored = main.track(HomeViewModel(repo, clock(day = wednesday), savedState = saved))
            collect(restored)
            assertEquals(monday, restored.awaitState { it.loaded }.selectedDate)
            // A fresh start, with nothing saved, is on today.
            val fresh = main.track(HomeViewModel(repo, clock(day = wednesday), savedState = SavedStateHandle()))
            collect(fresh)
            assertEquals(wednesday, fresh.awaitState { it.loaded }.selectedDate)
        }

    @Test
    fun checkInUsesOneClockReadingAndNeverWritesTheDayMood() =
        runBlocking {
            val clock = clock()
            val vm = main.track(HomeViewModel(repo, clock))
            val before = clock.reads

            vm.checkIn(5).join()
            val confirmation = vm.confirmations.first()

            assertEquals(1, clock.reads - before)
            val saved = repo.checkinsFor(monday).first().single()
            assertEquals(confirmation.checkinId, saved.id)
            assertEquals(5, saved.level)
            assertEquals(LocalTime.of(20, 0), saved.time)
            assertEquals(LocalTime.of(20, 0), confirmation.time)
            assertEquals(5, confirmation.level)
            assertNull(repo.dayMood(monday).first())
        }

    @Test
    fun checkInInsertsFirstThenSignalsTheWriteThenReadsTheDayMood() =
        runBlocking {
            val statements = CopyOnWriteArrayList<String>()
            val context = ApplicationProvider.getApplicationContext<Context>()
            val spyDb =
                Room
                    .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                    .allowMainThreadQueries()
                    .setQueryCallback({ sql, _ -> statements += sql }, Runnable::run)
                    .build()
            try {
                val vm = main.track(HomeViewModel(JournalRepository(spyDb), clock()))
                statements.clear()

                vm.checkIn(5) { statements += SIGNAL }.join()

                val insert = statements.indexOfFirst { it.startsWith("INSERT", ignoreCase = true) }
                val signal = statements.indexOf(SIGNAL)
                val moodRead = statements.indexOfFirst { it.contains("day_moods", ignoreCase = true) }
                assertTrue("statements: $statements", insert in 0 until signal)
                assertTrue("statements: $statements", signal < moodRead)
            } finally {
                spyDb.close()
            }
        }

    @Test
    fun checkInKeepsDateAndTimeFromTheSameInstantJustBeforeMidnight() =
        runBlocking {
            val clock = clock()
            val vm = main.track(HomeViewModel(repo, clock))
            advance(4.hours - 1.seconds) // 23:59:59
            vm.checkIn(2).join()
            val saved = repo.checkinsFor(monday).first().single()
            assertEquals(LocalTime.of(23, 59, 59), saved.time)
        }

    @Test
    fun tappingWhileTheDayMoodIsExplicitLeavesItUnchanged() =
        runBlocking {
            repo.setDayMood(monday, 2)
            val vm = main.track(HomeViewModel(repo, clock()))
            collect(vm)

            vm.checkIn(5).join()

            assertEquals(1, repo.checkinCount())
            val ui = vm.awaitState { it.items.isNotEmpty() }
            assertEquals(2, ui.week.first().moodLevel)
            assertTrue(ui.week.first().isExplicit)
            assertEquals(2, repo.dayMood(monday).first()?.level)
            // The confirmation tells the user today stays at the explicit mood.
            assertEquals(2, vm.confirmations.first().explicitDayMood)
        }

    @Test
    fun undoDeletesExactlyTheCheckinAddedByThatTapEvenWhenOthersWereAddedSince() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock()))
            val ids = mutableListOf<Long>()
            repeat(3) { level ->
                vm.checkIn(level + 1).join()
                ids += vm.confirmations.first().checkinId
            }
            assertEquals(3, ids.toSet().size)

            vm.undoCheckIn(ids[1]).join()

            assertEquals(listOf(ids[0], ids[2]), repo.checkinsFor(monday).first().map { it.id })
        }

    @Test
    fun theConfirmationHasNoExplicitMoodWhenTheDayMoodIsAutomatic() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock()))
            vm.checkIn(4).join()
            assertNull(vm.confirmations.first().explicitDayMood)
        }

    @Test
    fun deletingFromHomeEmitsAnUndoThatRestoresTheEntryAndItsLink() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock()))
            val entry = repo.addEntry(monday, LocalTime.of(8, 0), "walk")
            val checkin = repo.addCheckin(monday, LocalTime.of(8, 0), 4, entry)

            vm.delete(DayItem.EntryItem(repo.getEntry(entry)!!, moodLevel = 4)).join()
            val deleted = vm.pendingDeletions.value.single()
            assertNull(repo.getEntry(entry))
            assertNull(repo.getCheckin(checkin)!!.entryId)

            vm.undoDelete(deleted).join()
            assertEquals("walk", repo.getEntry(entry)!!.text)
            assertEquals(entry, repo.getCheckin(checkin)!!.entryId)
        }

    @Test
    fun undoIsANoOpWhenTheCheckinIsAlreadyGone() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock()))
            vm.checkIn(4).join()
            val id = vm.confirmations.first().checkinId
            vm.checkIn(3).join()

            vm.undoCheckIn(id).join()
            vm.undoCheckIn(id).join()
            vm.undoCheckIn(9_999).join()

            assertEquals(listOf(3), repo.checkinsFor(monday).first().map { it.level })
        }

    @Test
    fun undoKeepsACheckinThatAnEntryHasTakenSince() =
        runBlocking {
            val vm = main.track(HomeViewModel(repo, clock()))
            vm.checkIn(4).join()
            val id = vm.confirmations.first().checkinId
            // The user attached it to a new entry before tapping Undo.
            val entry = repo.addEntry(monday, LocalTime.of(9, 30), "walk", checkinId = id)

            vm.undoCheckIn(id).join()

            assertEquals(entry, repo.getCheckin(id)!!.entryId)
            assertEquals(listOf(4), repo.checkinsFor(monday).first().map { it.level })
        }

    private companion object {
        const val SIGNAL = "SIGNAL"
    }
}
