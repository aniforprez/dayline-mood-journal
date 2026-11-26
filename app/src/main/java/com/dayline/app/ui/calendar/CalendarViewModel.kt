package com.dayline.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.domain.DayOverview
import com.dayline.app.domain.DayOverviewBuilder
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.TimelineBuilder
import com.dayline.app.ui.day.TimelineDeleter
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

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
    private val cursor = MonthCursor(clock)

    /** Deletions from the timeline whose Undo is still on offer, oldest first. */
    val pendingDeletions: StateFlow<List<DeletedItem>> = deleter.pending

    private val monthData = cursor.monthData(repository)

    val state: StateFlow<CalendarUi> =
        combine(cursor.position, monthData, order, todayTicker(clock)) { position, data, sortOrder, day ->
            // The data may be a moment behind a month change; it is shown with its own month until it catches up.
            val selected = position.selected?.takeIf { YearMonth.from(it) == data.month }
            buildUi(data, selected, sortOrder, day)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** Shows [month], or the current month if it is later: there is nothing to see after it. */
    fun setMonth(month: YearMonth) = cursor.setMonth(month)

    /** One month back from the month last asked for, so quick taps never lose a step while data loads. */
    fun previousMonth() = cursor.previousMonth()

    /** One month on from the month last asked for; stays on the current month at most. */
    fun nextMonth() = cursor.nextMonth()

    /** Selects [date]; a day after today or outside the shown month is ignored. */
    fun select(date: LocalDate) = cursor.select(date)

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    fun dismissDelete(item: DeletedItem) = deleter.dismiss(item)

    private fun emptyUi(): CalendarUi {
        val start = cursor.position.value
        return buildUi(MonthData.empty(start.month), start.selected, TimelineOrder.OLDEST_FIRST, LocalDate.now(clock))
            .copy(loaded = false)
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
        val overviews =
            (1..data.month.lengthOfMonth()).associate { day ->
                val date = data.month.atDay(day)
                date to
                    DayOverviewBuilder.build(
                        date,
                        entriesByDate[date].orEmpty(),
                        checkinsByDate[date].orEmpty(),
                        moodByDate[date],
                    )
            }
        val selectedItems =
            if (selected == null) {
                emptyList()
            } else {
                val entries = entriesByDate[selected].orEmpty()
                TimelineBuilder.build(entries, checkinsByDate[selected].orEmpty(), timelineOrder)
            }
        return CalendarUi(
            month = data.month,
            weeks = monthWeeks(data.month, firstDayOfWeek).map { week -> week.map { date -> overviews[date] } },
            selected = selected,
            selectedItems = selectedItems,
            today = todayDate,
        )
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
