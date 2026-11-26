package com.dayline.app.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.domain.MoodResolver
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class DayUi(
    val date: LocalDate,
    /** Effective day mood, or null when there is none. */
    val dayMood: Int?,
    /** True when the user set the day mood. */
    val isExplicit: Boolean,
    val items: List<DayItem>,
    /** False until the first read of the database, so the empty state does not flash. */
    val loaded: Boolean = true,
)

/** The date in a route argument, or [today] when it is missing, malformed or in the future. */
fun parseDateArgument(
    raw: String?,
    today: LocalDate,
): LocalDate {
    val parsed =
        try {
            raw?.let { LocalDate.parse(it) }
        } catch (_: DateTimeException) {
            null
        }
    return if (parsed == null || parsed.isAfter(today)) today else parsed
}

class DayViewModel(
    private val repository: JournalRepository,
    val date: LocalDate,
    private val clock: Clock,
    order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
) : ViewModel() {
    private val deleter = TimelineDeleter(repository, viewModelScope)

    private val refusalChannel = Channel<Unit>(Channel.BUFFERED)

    /** Deletions whose Undo is still on offer, oldest first. */
    val pendingDeletions: StateFlow<List<DeletedItem>> = deleter.pending

    /** One item each time [addCheckin] refuses a future time, so the screen can say why nothing was added. */
    val refusals: Flow<Unit> = refusalChannel.receiveAsFlow()

    val state: StateFlow<DayUi> =
        combine(
            repository.entriesFor(date),
            repository.checkinsFor(date),
            repository.dayMood(date),
            // Nothing is shown until the order is known, so the list never appears in the wrong order first.
            order,
        ) { entries, checkins, dayMood, timelineOrder ->
            DayUi(
                date = date,
                dayMood = MoodResolver.resolveDayMood(checkins, dayMood),
                isExplicit = dayMood != null,
                items = TimelineBuilder.build(entries, checkins, timelineOrder),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            DayUi(date, null, false, emptyList(), loaded = false),
        )

    fun setDayMood(level: Int): Job = viewModelScope.launch { repository.setDayMood(date, level) }

    /** Goes back to the latest check-in of the day. */
    fun clearDayMood(): Job = viewModelScope.launch { repository.clearDayMood(date) }

    /**
     * Adds a check-in at [time] on this day, or at the time of day it is now (to the second) when [time] is null.
     * Future days, and future times today, are refused, and [refusals] says so.
     */
    fun addCheckin(
        level: Int,
        time: LocalTime?,
    ): Job =
        viewModelScope.launch {
            val now = LocalDateTime.now(clock)
            val today = now.toLocalDate()
            val at = time ?: now.toLocalTime()
            val isFuture = date.isAfter(today) || (date == today && at.isAfter(now.toLocalTime()))
            if (isFuture) refusalChannel.send(Unit) else repository.addCheckin(date, at, level)
        }

    fun deleteEntry(id: Long): Job = deleter.deleteEntry(id)

    fun deleteCheckin(id: Long): Job = deleter.deleteCheckin(id)

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    fun dismissDelete(item: DeletedItem) = deleter.dismiss(item)

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            repository: JournalRepository,
            date: LocalDate,
            clock: Clock,
            order: Flow<TimelineOrder> = flowOf(TimelineOrder.OLDEST_FIRST),
        ) = viewModelFactory { initializer { DayViewModel(repository, date, clock, order) } }
    }
}
