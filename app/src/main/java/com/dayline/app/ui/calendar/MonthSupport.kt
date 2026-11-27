package com.dayline.app.ui.calendar

import com.dayline.app.ui.common.DAYS_IN_WEEK
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

/** The first day of the week for [locale], the same rule as the date picker in the editor. */
fun firstDayOfWeekFor(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

/** The month as rows of seven dates starting on [firstDayOfWeek]; null for cells before the 1st and after the last. */
internal fun monthWeeks(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
): List<List<LocalDate?>> {
    val leading = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + DAYS_IN_WEEK) % DAYS_IN_WEEK
    val cells = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    val trailing = (DAYS_IN_WEEK - cells.size % DAYS_IN_WEEK) % DAYS_IN_WEEK
    return (cells + List(trailing) { null }).chunked(DAYS_IN_WEEK)
}
