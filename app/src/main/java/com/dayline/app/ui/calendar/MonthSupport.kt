package com.dayline.app.ui.calendar

import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

internal const val DAYS_IN_WEEK = 7
internal const val STOP_TIMEOUT_MILLIS = 5_000L

/** The first day of the week for [locale], the same rule as the date picker in the editor. */
fun firstDayOfWeekFor(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

/** Where the user is: the visible month and the selected day, kept together so they never disagree. */
internal data class MonthPosition(
    val month: YearMonth,
    val selected: LocalDate?,
)

/**
 * The visible month and selected day shared by the Calendar and Mood screens. Opens on the current month with
 * today selected; a selection that is not in the new month is dropped when the month changes.
 */
internal class MonthCursor(
    private val clock: Clock,
) {
    private val mutablePosition = MutableStateFlow(initialPosition())
    val position: StateFlow<MonthPosition> = mutablePosition

    /** Shows [month], or the current month if it is later: there is nothing to see after it. */
    fun setMonth(month: YearMonth) {
        val shown = minOf(month, YearMonth.now(clock))
        mutablePosition.update { current ->
            MonthPosition(shown, current.selected?.takeIf { YearMonth.from(it) == shown })
        }
    }

    /** One month back from the month last asked for, so quick taps never lose a step while data loads. */
    fun previousMonth() = setMonth(mutablePosition.value.month.minusMonths(1))

    /** One month on from the month last asked for; stays on the current month at most. */
    fun nextMonth() = setMonth(mutablePosition.value.month.plusMonths(1))

    /** Selects [date]; a day after today or outside the shown month is ignored. */
    fun select(date: LocalDate) {
        mutablePosition.update { current ->
            if (date.isAfter(LocalDate.now(clock)) || YearMonth.from(date) != current.month) {
                current
            } else {
                current.copy(selected = date)
            }
        }
    }

    private fun initialPosition(): MonthPosition {
        val today = LocalDate.now(clock)
        return MonthPosition(YearMonth.from(today), today)
    }
}

/** Everything stored for one month, read with one set of range queries. */
internal data class MonthData(
    val month: YearMonth,
    val entries: List<EntryEntity>,
    val checkins: List<MoodCheckinEntity>,
    val dayMoods: List<DayMoodEntity>,
) {
    companion object {
        fun empty(month: YearMonth) = MonthData(month, emptyList(), emptyList(), emptyList())
    }
}

/** The shown month's data, read again when the month changes and kept live while it stays. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun MonthCursor.monthData(repository: JournalRepository): Flow<MonthData> =
    position
        .map { it.month }
        .distinctUntilChanged()
        .flatMapLatest { month ->
            val start = month.atDay(1)
            val end = month.atEndOfMonth()
            combine(
                repository.entriesBetween(start, end),
                repository.checkinsBetween(start, end),
                repository.dayMoodsBetween(start, end),
            ) { entries, checkins, moods -> MonthData(month, entries, checkins, moods) }
        }

/** Today's date, read now and again at each midnight; it only ticks while something collects it. */
internal fun todayTicker(clock: Clock): Flow<LocalDate> =
    flow {
        while (true) {
            val now = ZonedDateTime.now(clock)
            emit(now.toLocalDate())
            delay(untilNextMidnight(now))
        }
    }.distinctUntilChanged()

private fun untilNextMidnight(now: ZonedDateTime): Long {
    val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
    return Duration.between(now, midnight).toMillis().coerceAtLeast(1)
}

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
