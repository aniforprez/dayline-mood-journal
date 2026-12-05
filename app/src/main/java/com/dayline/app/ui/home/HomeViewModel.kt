package com.dayline.app.ui.home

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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

data class HomeUi(
    /** The current week, seven days from the first day of the week; the days after [todayDate] are future. */
    val week: List<DayOverview>,
    /** Today's check-ins and entries as one timeline, in [order]. */
    val todayItems: List<DayItem>,
    val todayDate: LocalDate,
    val order: TimelineOrder = TimelineOrder.OLDEST_FIRST,
    /** False until the first read of the database and the settings, so nothing shows in a wrong order or empty. */
    val loaded: Boolean = true,
)

/**
 * Result of a mood tap: the check-in it added, so its snackbar can offer Undo for exactly that one.
 * [explicitDayMood] is today's mood when the user set it; the snackbar then says today stays at that mood.
 */
data class CheckInConfirmation(
    val checkinId: Long,
    val level: Int,
    val time: LocalTime,
    val explicitDayMood: Int? = null,
)

class HomeViewModel(
    private val repository: JournalRepository,
    private val clock: Clock,
    private val order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
    private val firstDay: Flow<DayOfWeek> = flowOf(DayOfWeek.MONDAY),
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val confirmationChannel = Channel<CheckInConfirmation>(Channel.BUFFERED)
    private val deleter = TimelineDeleter(repository, viewModelScope)

    /** Deletions from the timeline whose Undo is still on offer, oldest first. */
    val pendingDeletions: StateFlow<List<DeletedItem>> = deleter.pending

    /** One confirmation per check-in added by [checkIn], in order. */
    val confirmations: Flow<CheckInConfirmation> = confirmationChannel.receiveAsFlow()

    /**
     * Today's date: read now, again when [refreshToday] is called, and again at each midnight. The ticker only
     * runs while something collects [state].
     */
    private val today: Flow<LocalDate> =
        refresh
            .flatMapLatest {
                flow {
                    while (true) {
                        val now = ZonedDateTime.now(clock)
                        emit(now.toLocalDate())
                        delay(untilNextMidnight(now))
                    }
                }
            }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<HomeUi> =
        today
            .flatMapLatest { observeWeek(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyUi())

    /** Re-reads the date and zone from the clock; call on resume (the system zone may have changed). */
    fun refreshToday() {
        refresh.update { it + 1 }
    }

    /**
     * Adds a check-in for now. Date and time come from a single clock reading. The write comes first; [onWritten]
     * gets the new check-in's id at once after it (the face's flight starts from there), and only then is the day
     * mood read for the confirmation.
     */
    fun checkIn(
        level: Int,
        onWritten: (checkinId: Long) -> Unit = {},
    ): Job =
        viewModelScope.launch {
            val now = LocalDateTime.now(clock)
            val time = now.toLocalTime()
            val id = repository.addCheckin(now.toLocalDate(), time, level)
            onWritten(id)
            val explicit = repository.dayMood(now.toLocalDate()).first()?.level
            confirmationChannel.send(CheckInConfirmation(id, level, time, explicit))
        }

    /** Deletes the check-in with [id] only; does nothing if it is already gone. */
    fun undoCheckIn(id: Long): Job = viewModelScope.launch { repository.deleteCheckinById(id) }

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    fun dismissDelete(item: DeletedItem) = deleter.dismiss(item)

    private fun emptyUi(): HomeUi {
        val today = LocalDate.now(clock)
        return buildUi(today, DayOfWeek.MONDAY, emptyList(), emptyList(), emptyList(), TimelineOrder.OLDEST_FIRST)
            .copy(loaded = false)
    }

    /** Only up to today is read: the days after it are future and show nothing. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeWeek(today: LocalDate): Flow<HomeUi> =
        firstDay.flatMapLatest { first ->
            val weekStart = weekStartOf(today, first)
            combine(
                repository.entriesBetween(weekStart, today),
                repository.checkinsBetween(weekStart, today),
                repository.dayMoodsBetween(weekStart, today),
                order,
            ) { entries, checkins, moods, timelineOrder ->
                buildUi(today, first, entries, checkins, moods, timelineOrder)
            }
        }

    private fun buildUi(
        today: LocalDate,
        firstDay: DayOfWeek,
        entries: List<EntryEntity>,
        checkins: List<MoodCheckinEntity>,
        dayMoods: List<DayMoodEntity>,
        timelineOrder: TimelineOrder,
    ): HomeUi {
        val entriesByDate = entries.groupBy { it.date }
        val checkinsByDate = checkins.groupBy { it.date }
        val moodByDate = dayMoods.associateBy { it.date }
        val first = weekStartOf(today, firstDay)
        val week =
            (0 until WEEK_DAYS).map { offset ->
                val date = first.plusDays(offset)
                if (date.isAfter(today)) {
                    DayOverview(date, entryCount = 0, moodLevel = null, isExplicit = false, isFuture = true)
                } else {
                    DayOverviewBuilder.build(
                        date,
                        entriesByDate[date].orEmpty(),
                        checkinsByDate[date].orEmpty(),
                        moodByDate[date],
                    )
                }
            }
        return HomeUi(
            week = week,
            todayItems =
                TimelineBuilder.build(entriesByDate[today].orEmpty(), checkinsByDate[today].orEmpty(), timelineOrder),
            todayDate = today,
            order = timelineOrder,
        )
    }

    private fun untilNextMidnight(now: ZonedDateTime): Long {
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return Duration.between(now, midnight).toMillis().coerceAtLeast(1)
    }

    companion object {
        private const val WEEK_DAYS = 7L // Long: added to a date
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            repository: JournalRepository,
            clock: Clock,
            order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
            firstDay: Flow<DayOfWeek> = flowOf(DayOfWeek.MONDAY),
        ) = viewModelFactory { initializer { HomeViewModel(repository, clock, order, firstDay) } }
    }
}

/** The first day of the week that holds [today], given the week's [firstDay]. */
private fun weekStartOf(
    today: LocalDate,
    firstDay: DayOfWeek,
): LocalDate = today.with(TemporalAdjusters.previousOrSame(firstDay))
