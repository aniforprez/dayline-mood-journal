package com.dayline.app.ui.common

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class PeriodCursorTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 11, 23)

    private fun cursor(
        saved: SavedStateHandle = SavedStateHandle(),
        firstDay: DayOfWeek = DayOfWeek.MONDAY,
    ) = PeriodCursor(clock, firstDay, saved)

    private fun month(
        y: Int,
        m: Int,
    ) = Periods.containing(LocalDate.of(y, m, 1), Granularity.MONTH, DayOfWeek.MONDAY)

    @Test
    fun opensOnTheMonthContainingToday() {
        assertEquals(month(2026, 11), cursor().period.value)
    }

    @Test
    fun threeQuickTapsBackMoveThreePeriodsFromTheRequestedOne() {
        val cursor = cursor()
        cursor.previous()
        cursor.previous()
        cursor.previous()
        assertEquals(month(2026, 8), cursor.period.value)
    }

    @Test
    fun nextNeverPassesThePeriodContainingToday() {
        val cursor = cursor()
        cursor.previous()
        cursor.next()
        cursor.next()
        cursor.next()
        assertEquals(month(2026, 11), cursor.period.value)
    }

    @Test
    fun theGranularityChangesTheKindAndKeepsTheTimeAndNextStaysInBounds() {
        val cursor = cursor()
        cursor.setGranularity(Granularity.YEAR)
        assertEquals(Periods.containing(today, Granularity.YEAR, DayOfWeek.MONDAY), cursor.period.value)
        cursor.previous()
        assertEquals(2025, cursor.period.value.start.year)
        cursor.setGranularity(Granularity.WEEK)
        assertEquals(
            Periods.containing(LocalDate.of(2025, 12, 31), Granularity.WEEK, DayOfWeek.MONDAY),
            cursor.period.value,
        )
    }

    @Test
    fun theChoiceSurvivesAnotherCursorOverTheSameSavedState() {
        val saved = SavedStateHandle()
        val first = cursor(saved)
        first.setGranularity(Granularity.WEEK)
        first.previous()
        first.previous()
        assertEquals(first.period.value, cursor(saved).period.value)
    }

    @Test
    fun aSavedPeriodAfterTodayFallsBackToTheOneContainingToday() {
        val saved = SavedStateHandle()
        saved["period_granularity"] = "MONTH"
        saved["period_start"] = today.plusMonths(3).toEpochDay()
        assertEquals(month(2026, 11), cursor(saved).period.value)
    }

    @Test
    fun theWeekFollowsTheLocalesFirstDay() {
        val cursor = cursor(firstDay = DayOfWeek.SUNDAY)
        cursor.setGranularity(Granularity.WEEK)
        assertEquals(LocalDate.of(2026, 11, 22), cursor.period.value.start)
    }
}
