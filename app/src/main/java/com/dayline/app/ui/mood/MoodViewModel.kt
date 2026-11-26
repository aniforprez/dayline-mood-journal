package com.dayline.app.ui.mood

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.domain.MoodResolver
import com.dayline.app.ui.calendar.MonthCursor
import com.dayline.app.ui.calendar.MonthData
import com.dayline.app.ui.calendar.STOP_TIMEOUT_MILLIS
import com.dayline.app.ui.calendar.firstDayOfWeekFor
import com.dayline.app.ui.calendar.monthData
import com.dayline.app.ui.calendar.monthWeeks
import com.dayline.app.ui.calendar.todayTicker
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/** One check-in of the selected day, as the detail lists it. */
data class DayCheckin(
    val id: Long,
    val time: LocalTime,
    val level: Int,
)

data class MoodUi(
    val month: YearMonth,
    /** Every date of [month] in order, with its effective mood level (null when the day has none). */
    val days: List<Pair<LocalDate, Int?>>,
    /** The day whose detail is shown below the grid; always a day of [month], never a future one. */
    val selected: LocalDate?,
    /** The level of each day of [month] in order, null on days with no mood: what the trend line draws. */
    val trend: List<Int?>,
    /** The month as rows of seven cells, in week order; null for the days before the 1st and after the last. */
    val weeks: List<List<LocalDate?>>,
    /** Today, so the grid can mark it and disable the days after it. */
    val today: LocalDate,
    /** The selected day's effective mood, or null. */
    val selectedMood: Int? = null,
    /** True when the user set the selected day's mood, false when it comes from its latest check-in. */
    val selectedIsExplicit: Boolean = false,
    /** The selected day's check-ins by time. */
    val selectedCheckins: List<DayCheckin> = emptyList(),
    /** False until the first read of the database, so nothing shows empty before the data is there. */
    val loaded: Boolean = true,
)

/**
 * The Mood tab: the month's mood by day, as an emoji grid and a trend line, and the selected day's detail. The
 * visible month is read with one set of range queries, as on the Calendar. Opens on the current month with today
 * selected; changing month drops a selection that is not in the new month. [firstDayOfWeek] is the first column.
 */
class MoodViewModel(
    repository: JournalRepository,
    private val clock: Clock,
    private val firstDayOfWeek: DayOfWeek = firstDayOfWeekFor(Locale.getDefault()),
) : ViewModel() {
    private val cursor = MonthCursor(clock)

    val state: StateFlow<MoodUi> =
        combine(cursor.position, cursor.monthData(repository), todayTicker(clock)) { position, data, todayDate ->
            // The data may be a moment behind a month change; it is shown with its own month until it catches up.
            val selected = position.selected?.takeIf { YearMonth.from(it) == data.month }
            buildUi(data, selected, todayDate)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** Shows [month], or the current month if it is later: there is nothing to see after it. */
    fun setMonth(month: YearMonth) = cursor.setMonth(month)

    /** One month back from the month last asked for, so quick taps never lose a step while data loads. */
    fun previousMonth() = cursor.previousMonth()

    /** One month on from the month last asked for; stays on the current month at most. */
    fun nextMonth() = cursor.nextMonth()

    /** Selects [date]; a day after today or outside the shown month is ignored. */
    fun select(date: LocalDate) = cursor.select(date)

    private fun emptyUi(): MoodUi {
        val start = cursor.position.value
        return buildUi(MonthData.empty(start.month), start.selected, LocalDate.now(clock)).copy(loaded = false)
    }

    private fun buildUi(
        data: MonthData,
        selected: LocalDate?,
        todayDate: LocalDate,
    ): MoodUi {
        val checkinsByDate = data.checkins.groupBy { it.date }
        val moodByDate = data.dayMoods.associateBy { it.date }
        val days =
            (1..data.month.lengthOfMonth()).map { day ->
                val date = data.month.atDay(day)
                date to MoodResolver.resolveDayMood(checkinsByDate[date].orEmpty(), moodByDate[date])
            }
        val selectedMood = selected?.let { date -> days.first { it.first == date }.second }
        return MoodUi(
            month = data.month,
            days = days,
            selected = selected,
            trend = days.map { it.second },
            weeks = monthWeeks(data.month, firstDayOfWeek),
            today = todayDate,
            selectedMood = selectedMood,
            selectedIsExplicit = selected != null && moodByDate[selected] != null,
            selectedCheckins =
                selected
                    ?.let { checkinsByDate[it] }
                    .orEmpty()
                    .sortedWith(compareBy<MoodCheckinEntity> { it.time }.thenBy { it.id })
                    .map { DayCheckin(it.id, it.time, it.level) },
        )
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            clock: Clock,
            firstDayOfWeek: DayOfWeek,
        ) = viewModelFactory { initializer { MoodViewModel(repository, clock, firstDayOfWeek) } }
    }
}
