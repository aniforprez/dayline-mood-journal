package com.dayline.app.ui.mood

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.ui.calendar.firstDay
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
import com.dayline.app.ui.settings.WeekStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

/** What the period shows: a trend line (Week and Month) or the year in squares (Year). */
sealed interface MoodBody {
    /** One entry per day of the period in order: its date and its level, null for a day with no mood or after today. */
    data class Trend(
        val dates: List<LocalDate>,
        val levels: List<Int?>,
    ) : MoodBody

    /** The year's rows and the level of each day that has a mood. */
    data class Year(
        val rows: List<YearRow>,
        val levels: Map<LocalDate, Int>,
    ) : MoodBody
}

data class MoodUi(
    val period: Period,
    val today: LocalDate,
    /** False on the period that holds today: there is nothing after it. */
    val canGoNext: Boolean,
    /** Days of the period with an effective mood ("N of M": N). */
    val recorded: Int,
    /** Days of the period up to and including today ("N of M": M). */
    val counted: Int,
    /** Days in a row with a mood, ending today (or yesterday while today has none yet). */
    val run: Int,
    /** Days per day-mood level, index 0 for level 1 to index 4 for level 5. */
    val mix: List<Int>,
    val body: MoodBody,
    /** False until the first read of the database, so nothing shows empty before the data is there. */
    val loaded: Boolean = true,
)

/**
 * The Mood tab: how many days of the period have a mood, the current run, the mix of day moods, and the trend (Week,
 * Month) or the year in squares (Year). The period is read with one set of range queries, as on the Calendar; the
 * run needs the days before it, so it has a read of its own. The shown period is kept in [savedState]. A day's mood is
 * its effective one: the one set for the day, else its latest check-in.
 */
class MoodViewModel(
    repository: JournalRepository,
    private val clock: Clock,
    private val firstDayOfWeek: DayOfWeek = WeekStart.SYSTEM.firstDay(Locale.getDefault()),
    savedState: SavedStateHandle? = null,
) : ViewModel() {
    private val cursor = PeriodCursor(clock, firstDayOfWeek, savedState)

    val state: StateFlow<MoodUi> =
        combine(cursor.periodData(repository), runOfDays(repository, clock), todayTicker(clock)) { data, run, today ->
            buildUi(data, run, today)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** One period back from the one last asked for, so quick taps never lose a step while data loads. */
    fun previous() = cursor.previous()

    /** One period on from the one last asked for; stays on the period holding today at most. */
    fun next() = cursor.next()

    fun setGranularity(granularity: Granularity) = cursor.setGranularity(granularity)

    private fun emptyUi(): MoodUi =
        buildUi(PeriodData.empty(cursor.period.value), run = 0, today = LocalDate.now(clock)).copy(loaded = false)

    private fun buildUi(
        data: PeriodData,
        run: Int,
        today: LocalDate,
    ): MoodUi {
        val period = data.period
        val moods = effectiveMoods(data.checkins, data.dayMoods).filterKeys { !it.isAfter(today) }
        val body =
            if (period.granularity == Granularity.YEAR) {
                MoodBody.Year(yearRows(period.start.year, firstDayOfWeek, today), moods)
            } else {
                val dates = generateSequence(period.start) { it.plusDays(1) }.takeWhile { it <= period.end }.toList()
                MoodBody.Trend(dates, dates.map { moods[it] })
            }
        return MoodUi(
            period = period,
            today = today,
            canGoNext = Periods.canGoNext(period, today),
            recorded = moods.size,
            counted = period.daysThrough(today),
            run = run,
            mix = moodMix(moods.values),
            body = body,
        )
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            clock: Clock,
            firstDayOfWeek: DayOfWeek,
        ) = viewModelFactory {
            initializer { MoodViewModel(repository, clock, firstDayOfWeek, createSavedStateHandle()) }
        }
    }
}

/** The first day the run could start from: older than any entry the app can hold. */
private val HISTORY_START: LocalDate = LocalDate.of(1970, 1, 1)

/** The current run of days with a mood, read from all the history so far and kept live. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun runOfDays(
    repository: JournalRepository,
    clock: Clock,
): Flow<Int> =
    todayTicker(clock)
        .flatMapLatest { today ->
            combine(
                repository.checkinsBetween(HISTORY_START, today),
                repository.dayMoodsBetween(HISTORY_START, today),
            ) { checkins, dayMoods -> moodRun(effectiveMoods(checkins, dayMoods).keys, today) }
        }.distinctUntilChanged()
