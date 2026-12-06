package com.dayline.app.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class WidgetDataTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private val today = LocalDate.of(2026, 12, 6)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun data() = WidgetData(repo)

    @Test
    fun anEmptyDayHasNoMood() =
        runTest {
            val snapshot = data().load(today)
            assertEquals(today, snapshot.today)
            assertNull(snapshot.todayMood)
        }

    @Test
    fun todaysMoodIsTheLatestCheckin() =
        runTest {
            repo.addCheckin(today, LocalTime.of(8, 0), 2)
            repo.addCheckin(today, LocalTime.of(16, 15), 4)
            assertEquals(4, data().load(today).todayMood)
        }

    @Test
    fun anExplicitDayMoodWinsOverCheckins() =
        runTest {
            repo.addCheckin(today, LocalTime.of(16, 15), 4)
            repo.setDayMood(today, 1)
            assertEquals(1, data().load(today).todayMood)
        }

    @Test
    fun otherDaysMoodsDoNotCount() =
        runTest {
            repo.addCheckin(today.minusDays(1), LocalTime.of(9, 0), 5)
            repo.setDayMood(today.plusDays(1), 3)
            assertNull(data().load(today).todayMood)
        }

    @Test
    fun theWeekIsTheLastSevenDaysEndingTodayOldestFirst() =
        runTest {
            val week = data().load(today).week
            assertEquals((6L downTo 0L).map { today.minusDays(it) }, week.map { it.date })
        }

    @Test
    fun eachDayOfTheWeekHasItsOwnMoodAndWhetherItHasEntries() =
        runTest {
            repo.addEntry(today.minusDays(6), LocalTime.of(9, 0), "first day of the strip")
            repo.addEntry(today.minusDays(6), LocalTime.of(10, 0), "and a second")
            repo.addCheckin(today.minusDays(6), LocalTime.of(9, 5), 2)
            repo.addCheckin(today.minusDays(3), LocalTime.of(9, 0), 5) // A mood and no entry.
            repo.addEntry(today.minusDays(2), LocalTime.of(9, 0), "an entry and no mood")
            repo.setDayMood(today, 1)
            repo.addEntry(today.minusDays(7), LocalTime.of(9, 0), "just outside the strip")
            val week = data().load(today).week.associateBy { it.date }
            assertEquals(WidgetDay(today.minusDays(6), moodLevel = 2, entryCount = 2), week[today.minusDays(6)])
            assertEquals(WidgetDay(today.minusDays(5), moodLevel = null, entryCount = 0), week[today.minusDays(5)])
            assertEquals(WidgetDay(today.minusDays(3), moodLevel = 5, entryCount = 0), week[today.minusDays(3)])
            assertEquals(WidgetDay(today.minusDays(2), moodLevel = null, entryCount = 1), week[today.minusDays(2)])
            assertEquals(WidgetDay(today, moodLevel = 1, entryCount = 0), week[today])
        }

    @Test
    fun todaysItemsAreTheDaysTimelineOldestFirst() =
        runTest {
            val late = repo.addEntry(today, LocalTime.of(19, 30), "Farmers market\nand a long walk")
            val checkin = repo.addCheckin(today, LocalTime.of(16, 15), 4)
            val early = repo.addEntry(today, LocalTime.of(8, 5), "Slow start")
            repo.addEntry(today.minusDays(1), LocalTime.of(7, 0), "yesterday")
            val items = data().load(today).items
            assertEquals(
                listOf(
                    WidgetItem(early, LocalTime.of(8, 5), moodLevel = null, text = "Slow start"),
                    WidgetItem(null, LocalTime.of(16, 15), moodLevel = 4, text = "", checkinId = checkin),
                    WidgetItem(late, LocalTime.of(19, 30), moodLevel = null, text = "Farmers market"),
                ),
                items,
            )
        }

    @Test
    fun theTimelineOrderSettingReversesTheItems() =
        runTest {
            repo.addEntry(today, LocalTime.of(8, 5), "morning")
            repo.addEntry(today, LocalTime.of(19, 30), "evening")
            val newestFirst = WidgetData(repo) { TimelineOrder.NEWEST_FIRST }
            assertEquals(listOf("evening", "morning"), newestFirst.load(today).items.map { it.text })
            assertEquals(listOf("morning", "evening"), data().load(today).items.map { it.text })
        }

    @Test
    fun anEntrysLinkedMoodShowsOnTheEntryAndMakesNoRowOfItsOwn() =
        runTest {
            val entry = repo.addEntry(today, LocalTime.of(12, 40), "Lunch with Meera")
            repo.addCheckin(today, LocalTime.of(12, 40), 3, entryId = entry)
            assertEquals(
                listOf(WidgetItem(entry, LocalTime.of(12, 40), moodLevel = 3, text = "Lunch with Meera")),
                data().load(today).items,
            )
        }

    @Test
    fun theFirstNonBlankLineOfAnEntryIsItsText() =
        runTest {
            repo.addEntry(today, LocalTime.of(9, 0), "\n  \n   Real first line  \nsecond")
            assertEquals(
                "Real first line",
                data()
                    .load(today)
                    .items
                    .single()
                    .text,
            )
        }

    @Test
    fun twoCheckinsInTheSameSecondGetDistinctListIds() =
        runTest {
            val entry = repo.addEntry(today, LocalTime.of(9, 0), "an entry")
            repo.addCheckin(today, LocalTime.of(9, 0, 5), 2)
            repo.addCheckin(today, LocalTime.of(9, 0, 5), 4)
            val ids = data().load(today).items.map { it.itemId() }
            assertEquals(3, ids.size)
            assertEquals("every row's id is unique", ids.size, ids.toSet().size)
            assertEquals("an entry keeps its own id", entry, ids.max())
            assertTrue("a check-in's id is negative", ids.filter { it != entry }.all { it < 0 })
        }

    @Test
    fun aCheckinItemCarriesItsOwnId() =
        runTest {
            val first = repo.addCheckin(today, LocalTime.of(9, 0, 5), 2)
            val second = repo.addCheckin(today, LocalTime.of(9, 0, 5), 4)
            assertEquals(
                setOf(first, second),
                data()
                    .load(today)
                    .items
                    .map { it.checkinId }
                    .toSet(),
            )
        }

    @Test
    fun theSnapshotFollowsTheDayItIsAskedFor() =
        runTest {
            repo.addCheckin(today, LocalTime.of(9, 0), 3)
            repo.addCheckin(today.plusDays(1), LocalTime.of(9, 0), 5)
            assertEquals(3, data().load(today).todayMood)
            assertEquals(5, data().load(today.plusDays(1)).todayMood)
        }
}
