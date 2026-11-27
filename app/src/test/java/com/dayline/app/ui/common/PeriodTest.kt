package com.dayline.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class PeriodTest {
    // Monday 23 November 2026.
    private val today = LocalDate.of(2026, 11, 23)
    private val monday = DayOfWeek.MONDAY
    private val sunday = DayOfWeek.SUNDAY

    private fun d(
        y: Int,
        m: Int,
        day: Int,
    ) = LocalDate.of(y, m, day)

    private fun period(
        granularity: Granularity,
        start: LocalDate,
        end: LocalDate,
    ) = Period(granularity, start, end)

    @Test
    fun aWeekStartsOnTheLocalesFirstDay() {
        val wednesday = d(2026, 11, 25)
        assertEquals(
            period(Granularity.WEEK, d(2026, 11, 23), d(2026, 11, 29)),
            Periods.containing(wednesday, Granularity.WEEK, monday),
        )
        assertEquals(
            period(Granularity.WEEK, d(2026, 11, 22), d(2026, 11, 28)),
            Periods.containing(wednesday, Granularity.WEEK, sunday),
        )
        assertEquals(
            period(Granularity.WEEK, d(2026, 11, 21), d(2026, 11, 27)),
            Periods.containing(wednesday, Granularity.WEEK, DayOfWeek.SATURDAY),
        )
    }

    @Test
    fun aMonthAndAYearAreTheCalendarOnes() {
        assertEquals(
            period(Granularity.MONTH, d(2026, 2, 1), d(2026, 2, 28)),
            Periods.containing(d(2026, 2, 14), Granularity.MONTH, monday),
        )
        assertEquals(
            period(Granularity.MONTH, d(2028, 2, 1), d(2028, 2, 29)),
            Periods.containing(d(2028, 2, 14), Granularity.MONTH, monday),
        )
        assertEquals(
            period(Granularity.YEAR, d(2026, 1, 1), d(2026, 12, 31)),
            Periods.containing(today, Granularity.YEAR, monday),
        )
    }

    @Test
    fun previousStepsBackOnePeriodOfTheSameKind() {
        val week = Periods.containing(today, Granularity.WEEK, monday)
        assertEquals(period(Granularity.WEEK, d(2026, 11, 16), d(2026, 11, 22)), Periods.previous(week, monday))
        val month = Periods.containing(today, Granularity.MONTH, monday)
        assertEquals(period(Granularity.MONTH, d(2026, 10, 1), d(2026, 10, 31)), Periods.previous(month, monday))
        val year = Periods.containing(today, Granularity.YEAR, monday)
        assertEquals(period(Granularity.YEAR, d(2025, 1, 1), d(2025, 12, 31)), Periods.previous(year, monday))
    }

    @Test
    fun nextStepsForwardButNeverPastThePeriodContainingToday() {
        val october = period(Granularity.MONTH, d(2026, 10, 1), d(2026, 10, 31))
        val november = period(Granularity.MONTH, d(2026, 11, 1), d(2026, 11, 30))
        assertEquals(november, Periods.next(october, today, monday))
        assertEquals(november, Periods.next(november, today, monday))
        val thisWeek = Periods.containing(today, Granularity.WEEK, monday)
        assertEquals(thisWeek, Periods.next(Periods.previous(thisWeek, monday), today, monday))
        assertEquals(thisWeek, Periods.next(thisWeek, today, monday))
    }

    @Test
    fun nextIsOnlyPossibleFromAPastPeriod() {
        assertFalse(Periods.canGoNext(Periods.containing(today, Granularity.MONTH, monday), today))
        assertFalse(Periods.canGoNext(Periods.containing(today, Granularity.WEEK, sunday), today))
        // The last day of the period is today: nothing is ahead.
        assertFalse(Periods.canGoNext(Periods.containing(d(2026, 11, 30), Granularity.MONTH, monday), d(2026, 11, 30)))
        assertTrue(Periods.canGoNext(period(Granularity.MONTH, d(2026, 10, 1), d(2026, 10, 31)), today))
    }

    @Test
    fun switchingKeepsTheTimeYouWereLookingAtAndNeverGoesAfterToday() {
        val week = Periods.containing(today, Granularity.WEEK, monday)
        assertEquals(
            period(Granularity.MONTH, d(2026, 11, 1), d(2026, 11, 30)),
            Periods.switchTo(week, Granularity.MONTH, today, monday),
        )
        val month = Periods.containing(today, Granularity.MONTH, monday)
        // The current month has today in it: the week shown is this week, not the month's last.
        assertEquals(week, Periods.switchTo(month, Granularity.WEEK, today, monday))
        val september = period(Granularity.MONTH, d(2026, 9, 1), d(2026, 9, 30))
        assertEquals(
            Periods.containing(d(2026, 9, 30), Granularity.WEEK, monday),
            Periods.switchTo(september, Granularity.WEEK, today, monday),
        )
        val year2025 = period(Granularity.YEAR, d(2025, 1, 1), d(2025, 12, 31))
        assertEquals(
            period(Granularity.MONTH, d(2025, 12, 1), d(2025, 12, 31)),
            Periods.switchTo(year2025, Granularity.MONTH, today, monday),
        )
    }

    @Test
    fun daysThroughCountsOnlyDaysUpToAndIncludingToday() {
        assertEquals(23, Periods.containing(today, Granularity.MONTH, monday).daysThrough(today))
        assertEquals(1, Periods.containing(today, Granularity.WEEK, monday).daysThrough(today))
        assertEquals(7, Periods.containing(today, Granularity.WEEK, sunday).daysThrough(today.plusDays(10)))
        assertEquals(31, period(Granularity.MONTH, d(2026, 10, 1), d(2026, 10, 31)).daysThrough(today))
        assertEquals(327, Periods.containing(today, Granularity.YEAR, monday).daysThrough(today))
        assertEquals(0, period(Granularity.MONTH, d(2026, 12, 1), d(2026, 12, 31)).daysThrough(today))
    }

    @Test
    fun containsIsInclusiveOfBothEnds() {
        val week = Periods.containing(today, Granularity.WEEK, monday)
        assertTrue(d(2026, 11, 23) in week && d(2026, 11, 29) in week)
        assertFalse(d(2026, 11, 22) in week || d(2026, 11, 30) in week)
    }
}
