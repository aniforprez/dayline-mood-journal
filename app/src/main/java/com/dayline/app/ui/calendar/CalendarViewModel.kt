package com.dayline.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.domain.DayOverviewBuilder
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.TimelineBuilder
import com.dayline.app.ui.day.TimelineDeleter
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

private const val DAYS_IN_WEEK = 7
private const val STOP_TIMEOUT_MILLIS = 5_000L

data class CalendarUi(
    val month: YearMonth,
    /** The month as rows of seven cells, in week order; null for the days before the 1st and after the last. */
    val weeks: List<List<DayOverview?>>,
    /** The day whose timeline is shown below the grid; always a day of [month], never a future one. */
    val selected: LocalDate?,
    /** The selected day's check-ins and entries as one timeline, in the user's order. */
    val selectedItems: List<DayItem>,
    /** Today, so the grid can mark it and disable the days after it. */
    val today: LocalDate,
    /** False until the first read of the database, so nothing shows empty before the data is there. */
    val loaded: Boolean = true,
)

/** The first day of the week for [locale], the same rule as the date picker in the editor. */
fun firstDayOfWeekFor(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

/** Where the user is: the visible month and the selected day, kept together so they never disagree. */
private data class Position(
    val month: YearMonth,
    val selected: LocalDate?,
)

private data class MonthData(
    val month: YearMonth,
    val entries: List<EntryEntity>,
    val checkins: List<MoodCheckinEntity>,
    val dayMoods: List<DayMoodEntity>,
)

/**
 * The month grid and the selected day's timeline. The visible month is read with one set of range queries
 * (entries, check-ins and day moods), not one per day. Opens on the current month with today selected;
 * changing month drops a selection that is not in the new month. [firstDayOfWeek] is the grid's first column.
 */
@Suppress("TooManyFunctions") // Month stepping, selection, delete/undo/dismiss: one small function each.
class CalendarViewModel(
    private val repository: JournalRepository,
    private val clock: Clock,
    private val order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
    private val firstDayOfWeek: DayOfWeek = firstDayOfWeekFor(Locale.getDefault()),
) : ViewModel() {
    private val deleter = TimelineDeleter(repository, viewModelScope)
    private val position = MutableStateFlow(initialPosition())

    /** Deletions from the timeline whose Undo is still on offer, oldest first. */
    val pendingDeletions: StateFlow<List<DeletedItem>> = deleter.pending

    @OptIn(ExperimentalCoroutinesApi::class)
    private val monthData: Flow<MonthData> =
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

    /** Today's date, read now and again at each midnight; the ticker only runs while something collects [state]. */
    private val today: Flow<LocalDate> =
        flow {
            while (true) {
                val now = ZonedDateTime.now(clock)
                emit(now.toLocalDate())
                delay(untilNextMidnight(now))
            }
        }.distinctUntilChanged()

    val state: StateFlow<CalendarUi> =
        combine(position, monthData, order, today) { position, data, timelineOrder, todayDate ->
            // The data may be a moment behind a month change; it is shown with its own month until it catches up.
            val selected = position.selected?.takeIf { YearMonth.from(it) == data.month }
            buildUi(data, selected, timelineOrder, todayDate)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** Shows [month], or the current month if it is later: there is nothing to see after it. */
    fun setMonth(month: YearMonth) {
        val shown = minOf(month, YearMonth.now(clock))
        position.update { current ->
            Position(shown, current.selected?.takeIf { YearMonth.from(it) == shown })
        }
    }

    /** One month back from the month last asked for, so quick taps never lose a step while data loads. */
    fun previousMonth() = setMonth(position.value.month.minusMonths(1))

    /** One month on from the month last asked for; stays on the current month at most. */
    fun nextMonth() = setMonth(position.value.month.plusMonths(1))

    /** Selects [date]; a day after today or outside the shown month is ignored. */
    fun select(date: LocalDate) {
        position.update { current ->
            if (date.isAfter(LocalDate.now(clock)) || YearMonth.from(date) != current.month) {
                current
            } else {
                current.copy(selected = date)
            }
        }
    }

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    fun dismissDelete(item: DeletedItem) = deleter.dismiss(item)

    private fun initialPosition(): Position {
        val today = LocalDate.now(clock)
        return Position(YearMonth.from(today), today)
    }

    private fun emptyUi(): CalendarUi {
        val start = position.value
        val data = MonthData(start.month, emptyList(), emptyList(), emptyList())
        return buildUi(data, start.selected, TimelineOrder.OLDEST_FIRST, LocalDate.now(clock)).copy(loaded = false)
    }

    private fun buildUi(
        data: MonthData,
        selected: LocalDate?,
        timelineOrder: TimelineOrder,
        todayDate: LocalDate,
    ): CalendarUi {
        val entriesByDate = data.entries.groupBy { it.date }
        val checkinsByDate = data.checkins.groupBy { it.date }
        val moodByDate = data.dayMoods.associateBy { it.date }
        val days =
            (1..data.month.lengthOfMonth()).map { day ->
                val date = data.month.atDay(day)
                DayOverviewBuilder.build(
                    date,
                    entriesByDate[date].orEmpty(),
                    checkinsByDate[date].orEmpty(),
                    moodByDate[date],
                )
            }
        val firstWeekday = data.month.atDay(1).dayOfWeek
        val leading = (firstWeekday.value - firstDayOfWeek.value + DAYS_IN_WEEK) % DAYS_IN_WEEK
        val cells = List(leading) { null } + days
        val trailing = (DAYS_IN_WEEK - cells.size % DAYS_IN_WEEK) % DAYS_IN_WEEK
        val selectedItems =
            if (selected == null) {
                emptyList()
            } else {
                val entries = entriesByDate[selected].orEmpty()
                TimelineBuilder.build(entries, checkinsByDate[selected].orEmpty(), timelineOrder)
            }
        return CalendarUi(
            month = data.month,
            weeks = (cells + List(trailing) { null }).chunked(DAYS_IN_WEEK),
            selected = selected,
            selectedItems = selectedItems,
            today = todayDate,
        )
    }

    private fun untilNextMidnight(now: ZonedDateTime): Long {
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return Duration.between(now, midnight).toMillis().coerceAtLeast(1)
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            clock: Clock,
            order: Flow<TimelineOrder>,
            firstDayOfWeek: DayOfWeek,
        ) = viewModelFactory { initializer { CalendarViewModel(repository, clock, order, firstDayOfWeek) } }
    }
}
