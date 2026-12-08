package com.dayline.app.ui.calendar

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Period
import com.dayline.app.ui.common.PeriodCursor
import com.dayline.app.ui.common.PeriodData
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.common.STOP_TIMEOUT_MILLIS
import com.dayline.app.ui.common.YearRow
import com.dayline.app.ui.common.periodData
import com.dayline.app.ui.common.todayTicker
import com.dayline.app.ui.common.yearRows
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.TimelineBuilder
import com.dayline.app.ui.day.TimelineDeleter
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.settings.WeekStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/**
 * Whether the selected day's timeline on the Calendar still lists check-ins (as neutral rows). The Calendar is the
 * journal view, so this is open to change: set it to false and only entries show.
 */
const val SHOW_CHECKINS_ON_TIMELINE = true

/** A day of the month grid and how many entries it has: the grid shows that as pips and nothing about mood. */
data class CalendarDay(
    val date: LocalDate,
    val entryCount: Int,
)

/** One entry of the Week list: its time and the first line of its text. */
data class WeekEntry(
    val id: Long,
    val time: LocalTime,
    val firstLine: String,
)

data class WeekDay(
    val date: LocalDate,
    val entries: List<WeekEntry>,
)

/** What the period shows. */
sealed interface CalendarBody {
    /** The seven days with their entries. */
    data class Week(
        val days: List<WeekDay>,
    ) : CalendarBody

    /**
     * The month as rows of seven cells, in week order (null before the 1st and after the last), and the timeline of
     * the [selected] day, a day of the month and never a future one.
     */
    data class Month(
        val weeks: List<List<CalendarDay?>>,
        val selected: LocalDate?,
        val items: List<DayItem>,
        /**
         * The timelines of the days just before and after [selected] (none after today), whichever month they are
         * in, for the swipe to show beside the dragged day.
         */
        val neighbours: Map<LocalDate, List<DayItem>> = emptyMap(),
    ) : CalendarBody

    /** The year's rows, and the number of entries of each day that has any (squares shade by it). */
    data class Year(
        val rows: List<YearRow>,
        val counts: Map<LocalDate, Int>,
    ) : CalendarBody
}

data class CalendarUi(
    val period: Period,
    val today: LocalDate,
    /** False on the period that holds today: there is nothing after it. */
    val canGoNext: Boolean,
    /** Days of the period with at least one entry ("N of M": N). */
    val daysWritten: Int,
    /** Days of the period up to and including today ("N of M": M). */
    val daysCounted: Int,
    val entryCount: Int,
    val body: CalendarBody,
    /** False until the first read of the database, so nothing shows empty before the data is there. */
    val loaded: Boolean = true,
)

/**
 * The Calendar tab: Week, Month or Year of the journal, never of mood. The period is read with one set of range
 * queries (entries, check-ins and day moods), not one per day, and is kept in [savedState]. The Month's selected
 * day starts as today and stays selected while it is in the shown month. [firstDayOfWeek] is the first column.
 */
@Suppress("TooManyFunctions", "LongParameterList") // Paging, selection, delete/undo/dismiss: one small function each.
class CalendarViewModel(
    private val repository: JournalRepository,
    private val clock: Clock,
    private val order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
    private val firstDayOfWeek: DayOfWeek = WeekStart.SYSTEM.firstDay(Locale.getDefault()),
    private val showCheckins: Boolean = SHOW_CHECKINS_ON_TIMELINE,
    savedState: SavedStateHandle? = null,
) : ViewModel() {
    private val deleter = TimelineDeleter(repository, viewModelScope)
    private val cursor = PeriodCursor(clock, firstDayOfWeek, savedState)
    private val selectedDay = MutableStateFlow<LocalDate?>(LocalDate.now(clock))

    /** Deletions from the timeline whose Undo is still on offer, oldest first. */
    val pendingDeletions: StateFlow<List<DeletedItem>> = deleter.pending

    /**
     * The rows of the day before a Month and the day after it, which the period does not hold: the neighbours of its
     * first and last day. Read once per period, so a day change inside the month restarts nothing.
     */
    private class Edges(
        val period: Period,
        val entries: List<EntryEntity>,
        val checkins: List<MoodCheckinEntity>,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val edges: Flow<Edges?> =
        // Only the Month body shows neighbours, so Week and Year do not run the queries.
        cursor.period.flatMapLatest { period ->
            if (period.granularity != Granularity.MONTH) {
                flowOf(null)
            } else {
                val (before, after) = period.start.minusDays(1) to period.end.plusDays(1)
                combine(
                    repository.entriesBetween(before, before),
                    repository.entriesBetween(after, after),
                    repository.checkinsBetween(before, before),
                    repository.checkinsBetween(after, after),
                ) { e1, e2, c1, c2 -> Edges(period, e1 + e2, c1 + c2) }
            }
        }

    val state: StateFlow<CalendarUi> =
        combine(
            cursor.periodData(repository),
            selectedDay,
            order,
            todayTicker(clock),
            edges,
        ) { data, selected, sorting, day, edge ->
            // A day chosen in a period that is not loaded yet waits for it, not shown against the old period's data.
            val waiting = selected != null && selected !in data.period && selected in cursor.period.value
            if (waiting) null else buildUi(data, selected, sorting, day).withEdges(edge, sorting)
        }.filterNotNull().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** One period back from the one last asked for, so quick taps never lose a step while data loads. */
    fun previous() = cursor.previous()

    /** One period on from the one last asked for; stays on the period holding today at most. */
    fun next() = cursor.next()

    fun setGranularity(granularity: Granularity) = cursor.setGranularity(granularity)

    /** Selects [date]; a day after today or outside the shown period is ignored. */
    fun select(date: LocalDate) {
        if (!date.isAfter(LocalDate.now(clock)) && date in cursor.period.value) selectedDay.value = date
    }

    /**
     * Makes [date] the chosen day (today if it is after today) and shows the period that holds it, whatever the
     * period was: a swipe to the next month's first day, or the Today button.
     */
    fun showDay(date: LocalDate) {
        val day = minOf(date, LocalDate.now(clock))
        // The period first: the day is then waited for, never shown against the old period (see [state]).
        cursor.showContaining(day)
        selectedDay.value = day
    }

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    fun dismissDelete(item: DeletedItem) = deleter.dismiss(item)

    private fun emptyUi(): CalendarUi {
        val empty = PeriodData.empty(cursor.period.value)
        return buildUi(empty, selectedDay.value, TimelineOrder.OLDEST_FIRST, LocalDate.now(clock)).copy(loaded = false)
    }

    private fun buildUi(
        data: PeriodData,
        selected: LocalDate?,
        timelineOrder: TimelineOrder,
        today: LocalDate,
    ): CalendarUi {
        val period = data.period
        val entries = data.entries.filter { !it.date.isAfter(today) }
        val entriesByDate = entries.groupBy { it.date }
        val body =
            when (period.granularity) {
                Granularity.WEEK -> weekBody(period, entriesByDate)
                Granularity.MONTH ->
                    monthBody(
                        data,
                        selected?.takeIf { it in period },
                        timelineOrder,
                        entriesByDate,
                        today,
                    )
                Granularity.YEAR ->
                    CalendarBody.Year(
                        yearRows(period.start.year, firstDayOfWeek, today),
                        entriesByDate.mapValues { it.value.size },
                    )
            }
        return CalendarUi(
            period = period,
            today = today,
            canGoNext = Periods.canGoNext(period, today),
            daysWritten = entriesByDate.size,
            daysCounted = period.daysThrough(today),
            entryCount = entries.size,
            body = body,
        )
    }

    /** The timeline of [date]: its entries and (if shown) check-ins out of the given lists. */
    private fun timelineOf(
        date: LocalDate,
        entries: List<EntryEntity>,
        checkins: List<MoodCheckinEntity>,
        timelineOrder: TimelineOrder,
    ): List<DayItem> =
        TimelineBuilder.build(
            entries.filter { it.date == date },
            if (showCheckins) checkins.filter { it.date == date } else emptyList(),
            timelineOrder,
        )

    /** Adds the neighbour of the Month's first or last day that lies in another month, once [edge] is read. */
    private fun CalendarUi.withEdges(
        edge: Edges?,
        timelineOrder: TimelineOrder,
    ): CalendarUi {
        val month = body as? CalendarBody.Month
        val selected = month?.selected
        if (month == null || selected == null || edge?.period != period) return this
        val outside =
            listOf(selected.minusDays(1), selected.plusDays(1))
                .filter { it !in period && !it.isAfter(today) }
                .associateWith { timelineOf(it, edge.entries, edge.checkins, timelineOrder) }
        return if (outside.isEmpty()) this else copy(body = month.copy(neighbours = month.neighbours + outside))
    }

    private fun weekBody(
        period: Period,
        entriesByDate: Map<LocalDate, List<EntryEntity>>,
    ): CalendarBody.Week =
        CalendarBody.Week(
            generateSequence(period.start) { it.plusDays(1) }
                .takeWhile { it <= period.end }
                .map { date ->
                    val byTime = compareBy<EntryEntity> { it.time }.thenBy { it.id }
                    val entries = entriesByDate[date].orEmpty().sortedWith(byTime)
                    WeekDay(date, entries.map { WeekEntry(it.id, it.time, firstLine(it.text)) })
                }.toList(),
        )

    private fun monthBody(
        data: PeriodData,
        selected: LocalDate?,
        timelineOrder: TimelineOrder,
        entriesByDate: Map<LocalDate, List<EntryEntity>>,
        today: LocalDate,
    ): CalendarBody.Month {
        val month = YearMonth.from(data.period.start)
        val days =
            (1..month.lengthOfMonth()).associate { day ->
                val date = month.atDay(day)
                date to CalendarDay(date, entriesByDate[date].orEmpty().size)
            }
        val items = selected?.let { timelineOf(it, data.entries, data.checkins, timelineOrder) }.orEmpty()
        // The days beside the selected one that the period holds, none after today (the others: see [withEdges]).
        val neighbours =
            listOfNotNull(selected?.minusDays(1), selected?.plusDays(1))
                .filter { it in data.period && !it.isAfter(today) }
                .associateWith { timelineOf(it, data.entries, data.checkins, timelineOrder) }
        return CalendarBody.Month(
            weeks = monthWeeks(month, firstDayOfWeek).map { week -> week.map { date -> days[date] } },
            selected = selected,
            items = items,
            neighbours = neighbours,
        )
    }

    private fun firstLine(text: String): String {
        val line = text.lineSequence().firstOrNull { it.isNotBlank() }
        return line?.trim().orEmpty()
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            clock: Clock,
            order: Flow<TimelineOrder>,
            firstDayOfWeek: DayOfWeek,
        ) = viewModelFactory {
            initializer {
                CalendarViewModel(
                    repository,
                    clock,
                    order,
                    firstDayOfWeek,
                    savedState = createSavedStateHandle(),
                )
            }
        }
    }
}
