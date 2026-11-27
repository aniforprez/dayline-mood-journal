package com.dayline.app.ui.common

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** How much time a tab shows at once. */
enum class Granularity { WEEK, MONTH, YEAR }

/** A stretch of whole days, [start] and [end] both included. */
data class Period(
    val granularity: Granularity,
    val start: LocalDate,
    val end: LocalDate,
) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    /** The days of the period up to and including [today], so a period that has not ended counts no future day. */
    fun daysThrough(today: LocalDate): Int {
        val last = if (end.isBefore(today)) end else today
        return if (last.isBefore(start)) 0 else ChronoUnit.DAYS.between(start, last).toInt() + 1
    }
}

/** The arithmetic of periods. Pure, so paging can be tested without a screen. */
object Periods {
    /** The period of [granularity] that holds [date]; a week starts on [firstDay]. */
    fun containing(
        date: LocalDate,
        granularity: Granularity,
        firstDay: DayOfWeek,
    ): Period =
        when (granularity) {
            Granularity.WEEK -> {
                val start = date.with(TemporalAdjusters.previousOrSame(firstDay))
                Period(granularity, start, start.plusDays(DAYS_IN_WEEK - 1L))
            }
            Granularity.MONTH -> {
                val month = YearMonth.from(date)
                Period(granularity, month.atDay(1), month.atEndOfMonth())
            }
            Granularity.YEAR -> Period(granularity, date.withDayOfYear(1), date.with(TemporalAdjusters.lastDayOfYear()))
        }

    /** The period just before [period], of the same kind. */
    fun previous(
        period: Period,
        firstDay: DayOfWeek,
    ): Period = containing(period.start.minusDays(1), period.granularity, firstDay)

    /** The period just after [period], but never one after the period holding [today]. */
    fun next(
        period: Period,
        today: LocalDate,
        firstDay: DayOfWeek,
    ): Period =
        if (canGoNext(period, today)) {
            containing(period.end.plusDays(1), period.granularity, firstDay)
        } else {
            period
        }

    /** There is something to go forward to only from a period that ended before [today]. */
    fun canGoNext(
        period: Period,
        today: LocalDate,
    ): Boolean = period.end.isBefore(today)

    /**
     * The period of [granularity] that holds what [period] was showing: its last day, or today if the period has not
     * ended, so switching from the current week to Month shows the current month, never a later one.
     */
    fun switchTo(
        period: Period,
        granularity: Granularity,
        today: LocalDate,
        firstDay: DayOfWeek,
    ): Period = containing(if (period.end.isAfter(today)) today else period.end, granularity, firstDay)
}

/** Days in a week. */
internal const val DAYS_IN_WEEK = 7
