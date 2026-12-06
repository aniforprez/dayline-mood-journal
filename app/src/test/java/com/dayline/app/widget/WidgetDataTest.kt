package com.dayline.app.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    private var locked = false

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

    private fun data() = WidgetData(repo) { locked }

    @Test
    fun anEmptyDayHasNoMood() =
        runTest {
            val snapshot = data().load(today)
            assertEquals(today, snapshot.today)
            assertNull(snapshot.todayMood)
            assertFalse(snapshot.locked)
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
    fun theSnapshotFollowsTheDayItIsAskedFor() =
        runTest {
            repo.addCheckin(today, LocalTime.of(9, 0), 3)
            repo.addCheckin(today.plusDays(1), LocalTime.of(9, 0), 5)
            assertEquals(3, data().load(today).todayMood)
            assertEquals(5, data().load(today.plusDays(1)).todayMood)
        }
}
