package com.dayline.app.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** A face on the Mood check-in widget adds a check-in for now with no app launch, then refreshes the widgets. */
@RunWith(RobolectricTestRunner::class)
class WidgetCheckinTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private var refreshes = 0

    private val clock = Clock.fixed(Instant.parse("2026-12-06T16:15:00Z"), ZoneOffset.UTC)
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

    private fun checkin() = WidgetCheckin(repo, clock) { refreshes++ }

    @Test
    fun aFaceAddsACheckinForNow() =
        runTest {
            checkin().add(4)
            val saved = repo.checkinsFor(today).first().single()
            assertEquals(4, saved.level)
            assertEquals(LocalTime.of(16, 15), saved.time)
            assertEquals(null, saved.entryId)
        }

    @Test
    fun theWidgetsRefreshAfterTheCheckinIsSaved() =
        runTest {
            checkin().add(2)
            assertEquals(1, refreshes)
        }

    @Test
    fun aSecondTapOfTheSameLevelWithinTwoSecondsIsIgnored() =
        runTest {
            val now = MutableClock(clock.instant())
            val widget = WidgetCheckin(repo, now) { refreshes++ }
            widget.add(4)
            now.instant = now.instant.plusMillis(1_500)
            widget.add(4)
            assertEquals(1, repo.checkinsFor(today).first().size)
            assertEquals(1, refreshes)
        }

    @Test
    fun aDifferentLevelOrALaterTapOfTheSameLevelIsAdded() =
        runTest {
            val now = MutableClock(clock.instant())
            val widget = WidgetCheckin(repo, now) { refreshes++ }
            widget.add(4)
            widget.add(2)
            now.instant = now.instant.plusSeconds(3)
            widget.add(4)
            assertEquals(listOf(4, 2, 4), repo.checkinsFor(today).first().map { it.level })
        }

    private class MutableClock(
        var instant: Instant,
    ) : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: java.time.ZoneId?) = this

        override fun instant() = instant
    }

    @Test
    fun aLevelOutsideOneToFiveWritesNothing() =
        runTest {
            checkin().add(0)
            checkin().add(6)
            assertTrue(repo.checkinsFor(today).first().isEmpty())
            assertEquals(0, refreshes)
        }
}
