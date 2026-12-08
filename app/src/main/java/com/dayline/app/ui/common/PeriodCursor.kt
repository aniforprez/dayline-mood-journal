package com.dayline.app.ui.common

import androidx.lifecycle.SavedStateHandle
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
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

internal const val STOP_TIMEOUT_MILLIS = 5_000L

private const val KEY_GRANULARITY = "period_granularity"
private const val KEY_START = "period_start"

/**
 * The period a tab shows, shared by Mood and Calendar. It opens on the month holding today, and the choice is
 * kept in [saved] (so it survives the process being recreated) and not in the settings. Steps run from the period
 * last asked for, not from what has loaded, so three quick taps move three periods; none goes past the period
 * holding today.
 */
internal class PeriodCursor(
    private val clock: Clock,
    private val firstDay: DayOfWeek,
    private val saved: SavedStateHandle? = null,
) {
    private val mutablePeriod = MutableStateFlow(restore())
    val period: StateFlow<Period> = mutablePeriod

    fun previous() = show(Periods.previous(mutablePeriod.value, firstDay))

    fun next() = show(Periods.next(mutablePeriod.value, LocalDate.now(clock), firstDay))

    fun setGranularity(granularity: Granularity) =
        show(Periods.switchTo(mutablePeriod.value, granularity, LocalDate.now(clock), firstDay))

    /** Shows the period of the current granularity that holds [date]. */
    fun showContaining(date: LocalDate) = show(Periods.containing(date, mutablePeriod.value.granularity, firstDay))

    private fun show(period: Period) {
        mutablePeriod.value = period
        saved?.set(KEY_GRANULARITY, period.granularity.name)
        saved?.set(KEY_START, period.start.toEpochDay())
    }

    private fun restore(): Period {
        val today = LocalDate.now(clock)
        val granularity = Granularity.entries.firstOrNull { it.name == saved?.get<String>(KEY_GRANULARITY) }
        val start = saved?.get<Long>(KEY_START)?.let { LocalDate.ofEpochDay(it) }
        if (granularity == null || start == null) return Periods.containing(today, Granularity.MONTH, firstDay)
        // The week start may have changed with the locale, and a stored period may be after today.
        return Periods.containing(minOf(start, today), granularity, firstDay)
    }
}

/** Everything stored for one period, read with one set of range queries. */
internal data class PeriodData(
    val period: Period,
    val entries: List<EntryEntity>,
    val checkins: List<MoodCheckinEntity>,
    val dayMoods: List<DayMoodEntity>,
) {
    companion object {
        fun empty(period: Period) = PeriodData(period, emptyList(), emptyList(), emptyList())
    }
}

/** The shown period's data, read again when the period changes and kept live while it stays. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun PeriodCursor.periodData(repository: JournalRepository): Flow<PeriodData> =
    period
        .flatMapLatest { period ->
            combine(
                repository.entriesBetween(period.start, period.end),
                repository.checkinsBetween(period.start, period.end),
                repository.dayMoodsBetween(period.start, period.end),
            ) { entries, checkins, moods -> PeriodData(period, entries, checkins, moods) }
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
