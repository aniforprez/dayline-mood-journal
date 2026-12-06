package com.dayline.app.domain

import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MoodResolverTest {
    private val day = LocalDate.of(2026, 11, 20)
    private val otherDay = LocalDate.of(2026, 11, 21)

    private fun checkin(
        id: Long,
        hour: Int,
        level: Int,
        date: LocalDate = day,
    ) = MoodCheckinEntity(id = id, date = date, time = LocalTime.of(hour, 0), level = level)

    private fun entry(
        id: Long,
        date: LocalDate = day,
    ) = EntryEntity(
        id = id,
        date = date,
        time = LocalTime.NOON,
        text = "text",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    @Test
    fun noCheckinsAndNoDayMoodIsNull() {
        assertNull(MoodResolver.resolveDayMood(emptyList(), null))
    }

    @Test
    fun latestCheckinWinsWithoutDayMood() {
        val checkins = listOf(checkin(1, 9, 2), checkin(2, 18, 4))
        assertEquals(4, MoodResolver.resolveDayMood(checkins, null))
    }

    @Test
    fun latestCheckinDoesNotDependOnListOrder() {
        val checkins = listOf(checkin(2, 18, 4), checkin(3, 7, 1), checkin(1, 9, 2))
        assertEquals(4, MoodResolver.resolveDayMood(checkins, null))
        assertEquals(4, MoodResolver.resolveDayMood(checkins.reversed(), null))
    }

    @Test
    fun explicitDayMoodWins() {
        val checkins = listOf(checkin(1, 9, 2), checkin(2, 18, 4))
        assertEquals(5, MoodResolver.resolveDayMood(checkins, DayMoodEntity(day, 5)))
    }

    @Test
    fun explicitDayMoodWithoutCheckinsIsUsed() {
        assertEquals(3, MoodResolver.resolveDayMood(emptyList(), DayMoodEntity(day, 3)))
    }

    @Test
    fun sameTimeCheckinsTieBreakByHigherIdInAnyOrder() {
        val checkins = listOf(checkin(7, 9, 1), checkin(9, 9, 5), checkin(8, 9, 3))
        assertEquals(5, MoodResolver.resolveDayMood(checkins, null))
        assertEquals(5, MoodResolver.resolveDayMood(checkins.reversed(), null))
        assertEquals(5, MoodResolver.resolveDayMood(listOf(checkins[1], checkins[2], checkins[0]), null))
    }

    @Test
    fun builderCountsEntriesAndReportsExplicitMood() {
        val overview =
            DayOverviewBuilder.build(
                day,
                listOf(entry(1), entry(2)),
                listOf(checkin(1, 9, 2), checkin(2, 18, 4)),
                DayMoodEntity(day, 5),
            )
        assertEquals(DayOverview(day, 2, 5, true, checkinMood = 4), overview)
    }

    @Test
    fun builderKeepsWhatTheCheckinsSayEvenWhenTheDayMoodIsSet() {
        val set = DayOverviewBuilder.build(day, emptyList(), listOf(checkin(1, 9, 2)), DayMoodEntity(day, 5))
        assertEquals(2, set.checkinMood)
        assertEquals(5, set.moodLevel)
        val none = DayOverviewBuilder.build(day, emptyList(), emptyList(), DayMoodEntity(day, 5))
        assertNull(none.checkinMood)
    }

    @Test
    fun builderFallsBackToLatestWhenDayMoodCleared() {
        val overview =
            DayOverviewBuilder.build(day, listOf(entry(1)), listOf(checkin(1, 9, 2), checkin(2, 18, 4)), null)
        assertEquals(4, overview.moodLevel)
        assertFalse(overview.isExplicit)
    }

    @Test
    fun builderReportsEmptyDay() {
        val overview = DayOverviewBuilder.build(day, emptyList(), emptyList(), null)
        assertEquals(DayOverview(day, 0, null, false), overview)
    }

    @Test
    fun builderMarksExplicitWhenNoCheckins() {
        val overview = DayOverviewBuilder.build(day, emptyList(), emptyList(), DayMoodEntity(day, 2))
        assertEquals(2, overview.moodLevel)
        assertTrue(overview.isExplicit)
    }

    @Test
    fun builderRejectsWrongDateItems() {
        assertThrows(IllegalArgumentException::class.java) {
            DayOverviewBuilder.build(day, listOf(entry(1, otherDay)), emptyList(), null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DayOverviewBuilder.build(day, emptyList(), listOf(checkin(1, 9, 3, otherDay)), null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DayOverviewBuilder.build(day, emptyList(), emptyList(), DayMoodEntity(otherDay, 3))
        }
    }
}
