package com.dayline.app.ui.common

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** Weeks in one row of the year view. */
internal const val WEEKS_PER_ROW = 2

/**
 * One row of the year view: two weeks side by side, [cells] being 14 days from [start]. A cell is null when its day
 * is not in the year or is after today. [monthStart] is the month whose first day is in this row, to be named.
 */
data class YearRow(
    val start: LocalDate,
    val monthStart: Month?,
    val cells: List<LocalDate?>,
)

/**
 * The rows of [year], two weeks to a row starting on [firstDay], from the week holding 1 January to the row holding
 * today (or the year's last day, for a past year). A future year has none.
 */
@Suppress("UnstableCollections") // About 27 rows of 14.
fun yearRows(
    year: Int,
    firstDay: DayOfWeek,
    today: LocalDate,
): List<YearRow> {
    val first = LocalDate.of(year, 1, 1)
    val last = first.with(TemporalAdjusters.lastDayOfYear())
    val limit = if (last.isBefore(today)) last else today
    val rows = mutableListOf<YearRow>()
    var start = first.with(TemporalAdjusters.previousOrSame(firstDay))
    while (!start.isAfter(limit)) {
        val days = (0 until DAYS_IN_WEEK * WEEKS_PER_ROW).map { start.plusDays(it.toLong()) }
        val cells = days.map { day -> day.takeIf { it.year == year && !it.isAfter(today) } }
        rows += YearRow(start, cells.firstOrNull { it?.dayOfMonth == 1 }?.month, cells)
        start = start.plusDays(DAYS_IN_WEEK * WEEKS_PER_ROW.toLong())
    }
    return rows
}
