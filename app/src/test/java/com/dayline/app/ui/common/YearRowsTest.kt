package com.dayline.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

class YearRowsTest {
    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun theFirstRowStartsOnTheFirstDayOfTheWeekOfJanuaryFirstAndNamesJanuary() {
        val rows = yearRows(2026, DayOfWeek.MONDAY, today)
        val first = rows.first()
        assertEquals(LocalDate.of(2025, 12, 29), first.start)
        assertEquals(14, first.cells.size)
        // 29, 30 and 31 December are not in the year.
        assertEquals(List(3) { null }, first.cells.take(3))
        assertEquals(LocalDate.of(2026, 1, 1), first.cells[3])
        assertEquals(LocalDate.of(2026, 1, 11), first.cells.last())
        assertEquals(Month.JANUARY, first.monthStart)
    }

    @Test
    fun aRowNamesTheMonthThatStartsInIt() {
        val rows = yearRows(2026, DayOfWeek.MONDAY, today)
        val november = rows.single { it.cells.contains(LocalDate.of(2026, 11, 1)) }
        assertEquals(Month.NOVEMBER, november.monthStart)
        assertEquals(LocalDate.of(2026, 10, 19), november.start)
        // Every month of the year up to today is named on exactly one row.
        assertEquals((1..11).map { Month.of(it) }, rows.mapNotNull { it.monthStart })
    }

    @Test
    fun rowsStopAtTheRowContainingTodayAndDaysAfterTodayAreBlank() {
        val rows = yearRows(2026, DayOfWeek.MONDAY, today)
        assertEquals(24, rows.size)
        val last = rows.last()
        assertEquals(LocalDate.of(2026, 11, 16), last.start)
        assertEquals(today, last.cells.filterNotNull().last())
        assertEquals(8, last.cells.count { it != null })
        assertNull(last.cells[8])
    }

    @Test
    fun aPastYearRunsToItsLastDayAndBlanksTheNextYear() {
        val rows = yearRows(2025, DayOfWeek.MONDAY, today)
        assertEquals(27, rows.size)
        assertEquals(LocalDate.of(2024, 12, 30), rows.first().start)
        val last = rows.last()
        assertEquals(LocalDate.of(2025, 12, 29), last.start)
        assertEquals(3, last.cells.count { it != null })
        assertEquals(LocalDate.of(2025, 12, 31), last.cells.filterNotNull().last())
    }

    @Test
    fun everyDayOfTheYearUpToTodayAppearsOnceInOrder() {
        val days = yearRows(2026, DayOfWeek.SUNDAY, today).flatMap { it.cells }.filterNotNull()
        assertEquals(327, days.size)
        assertTrue(days.zipWithNext().all { (a, b) -> b == a.plusDays(1) })
        assertEquals(LocalDate.of(2026, 1, 1), days.first())
    }

    @Test
    fun aFutureYearHasNoRows() {
        assertTrue(yearRows(2027, DayOfWeek.MONDAY, today).isEmpty())
    }
}
