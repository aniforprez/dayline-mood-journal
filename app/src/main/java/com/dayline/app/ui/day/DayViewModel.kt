package com.dayline.app.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.domain.MoodResolver
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
) : ViewModel() {
    private val deleter = TimelineDeleter(repository, viewModelScope)

    val deletions: Flow<DeletedItem> = deleter.deletions

    val state: StateFlow<DayUi> =
        combine(
            repository.entriesFor(date),
            repository.checkinsFor(date),
            repository.dayMood(date),
        ) { entries, checkins, dayMood ->
            DayUi(
                date = date,
                dayMood = MoodResolver.resolveDayMood(checkins, dayMood),
                isExplicit = dayMood != null,
                items = TimelineBuilder.build(entries, checkins),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            DayUi(date, null, false, emptyList(), loaded = false),
        )

    fun setDayMood(level: Int): Job = viewModelScope.launch { repository.setDayMood(date, level) }

    /** Goes back to the latest check-in of the day. */
    fun clearDayMood(): Job = viewModelScope.launch { repository.clearDayMood(date) }

    /** Adds a check-in at [time] on this day. Future days, and future times today, are refused. */
    fun addCheckin(
        level: Int,
        time: LocalTime,
    ): Job =
        viewModelScope.launch {
            val now = LocalDateTime.now(clock)
            val today = now.toLocalDate()
            val isFuture = date.isAfter(today) || (date == today && time.isAfter(now.toLocalTime()))
            if (!isFuture) repository.addCheckin(date, time, level)
        }

    fun deleteEntry(id: Long): Job = deleter.deleteEntry(id)

    fun deleteCheckin(id: Long): Job = deleter.deleteCheckin(id)

    fun delete(item: DayItem): Job = deleter.delete(item)

    fun undoDelete(item: DeletedItem): Job = deleter.undo(item)

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            repository: JournalRepository,
            date: LocalDate,
            clock: Clock,
        ) = viewModelFactory { initializer { DayViewModel(repository, date, clock) } }
    }
}
