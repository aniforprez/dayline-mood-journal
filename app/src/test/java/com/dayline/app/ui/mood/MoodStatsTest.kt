package com.dayline.app.ui.mood

import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.MoodCheckinEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class MoodStatsTest {
    private val today = LocalDate.of(2026, 11, 23)

    private fun days(vararg back: Long) = back.map { today.minusDays(it) }.toSet()

    @Test
    fun theRunCountsDaysInARowEndingToday() {
        assertEquals(3, moodRun(days(0, 1, 2), today))
    }

    @Test
    fun theRunEndsYesterdayWhenTodayHasNoMoodYet() {
        assertEquals(2, moodRun(days(1, 2), today))
    }

    @Test
    fun aGapEndsTheRun() {
        assertEquals(2, moodRun(days(0, 1, 3, 4, 5), today))
    }

    @Test
    fun noMoodTodayOrYesterdayMeansNoRun() {
        assertEquals(0, moodRun(days(2, 3), today))
        assertEquals(0, moodRun(emptySet(), today))
    }

    @Test
    fun daysAfterTodayDoNotCount() {
        assertEquals(1, moodRun(setOf(today, today.plusDays(1)), today))
    }

    @Test
    fun theMixCountsDaysPerLevelFromOneToFive() {
        assertEquals(listOf(0, 2, 0, 1, 3), moodMix(listOf(2, 5, 5, 4, 2, 5)))
        assertEquals(listOf(0, 0, 0, 0, 0), moodMix(emptyList()))
    }

    @Test
    fun theEffectiveMoodIsTheDayMoodElseTheLatestCheckin() {
        val a = LocalDate.of(2026, 11, 1)
        val b = LocalDate.of(2026, 11, 2)
        val c = LocalDate.of(2026, 11, 3)
        val checkins =
            listOf(
                MoodCheckinEntity(1, a, LocalTime.of(8, 0), 2),
                MoodCheckinEntity(2, a, LocalTime.of(18, 0), 4),
                MoodCheckinEntity(3, b, LocalTime.of(9, 0), 1),
            )
        val moods = listOf(DayMoodEntity(b, 5), DayMoodEntity(c, 3))
        assertEquals(mapOf(a to 4, b to 5, c to 3), effectiveMoods(checkins, moods))
    }
}
