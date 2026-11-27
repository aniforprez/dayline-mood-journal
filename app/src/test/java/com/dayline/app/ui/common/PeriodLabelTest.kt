package com.dayline.app.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class PeriodLabelTest {
    private val today = LocalDate.of(2026, 11, 23)
    private val locale = Locale.US

    private fun label(
        date: LocalDate,
        granularity: Granularity,
    ) = periodLabel(Periods.containing(date, granularity, DayOfWeek.SUNDAY), locale, today)

    @Test
    fun aWeekOfThisYearHasNoYear() {
        val label = label(today, Granularity.WEEK)
        assertTrue(label, label.contains("Nov") && label.contains("22") && label.contains("28"))
        assertFalse(label, label.contains("2026"))
    }

    @Test
    fun aWeekOfAnotherYearSaysWhichYear() {
        val label = label(LocalDate.of(2025, 11, 24), Granularity.WEEK)
        assertTrue(label, label.contains("2025"))
    }

    @Test
    fun aWeekAcrossTheNewYearNamesBothYears() {
        val label = label(LocalDate.of(2025, 12, 31), Granularity.WEEK)
        assertTrue(label, label.contains("2025") && label.contains("2026"))
    }

    @Test
    fun aMonthAndAYearAlwaysCarryTheirYear() {
        assertTrue(label(today, Granularity.MONTH).contains("2026"))
        assertTrue(label(LocalDate.of(2024, 3, 1), Granularity.MONTH).contains("2024"))
        assertTrue(label(LocalDate.of(2024, 3, 1), Granularity.YEAR).contains("2024"))
    }
}
