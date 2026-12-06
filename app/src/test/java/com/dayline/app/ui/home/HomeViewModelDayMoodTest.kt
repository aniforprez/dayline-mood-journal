package com.dayline.app.ui.home

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.domain.DayOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

/** Setting and clearing a day's mood from the week strip's drawer, as the strip and the drawer see it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelDayMoodTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private val monday = LocalDate.of(2026, 11, 23)
    private val tuesday = monday.plusDays(1)
    private val clock = Clock.fixed(tuesday.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        main.stopViewModels()
        db.close()
    }

    private suspend fun HomeViewModel.awaitMonday(predicate: (DayOverview) -> Boolean) =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(10.seconds) { state.first { it.loaded && predicate(it.week.first()) } }
                ?: error("Timed out; last state: ${state.value}")
        }.week.first()

    @Test
    fun settingADayMoodWinsOverItsCheckinsAndRemembersWhatTheyAreAndClearingGoesBack() =
        runBlocking {
            repo.addCheckin(monday, LocalTime.of(9, 0), 2)
            val vm = main.track(HomeViewModel(repo, clock))
            val automatic = vm.awaitMonday { it.moodLevel == 2 }
            assertFalse(automatic.isExplicit)
            assertEquals(2, automatic.checkinMood)

            vm.setDayMood(monday, 5).join()
            val set = vm.awaitMonday { it.isExplicit }
            assertEquals(5, set.moodLevel)
            assertEquals(2, set.checkinMood)

            vm.clearDayMood(monday).join()
            val cleared = vm.awaitMonday { !it.isExplicit }
            assertEquals(2, cleared.moodLevel)
            assertNull(repo.dayMood(monday).first())
            assertTrue(cleared.checkinMood == 2)
        }
}
