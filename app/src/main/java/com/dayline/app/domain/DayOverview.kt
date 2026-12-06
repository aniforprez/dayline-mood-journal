package com.dayline.app.domain

import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import java.time.LocalDate

data class DayOverview(
    val date: LocalDate,
    val entryCount: Int,
    /** Effective day mood. */
    val moodLevel: Int?,
    /** True when the user set the day mood. */
    val isExplicit: Boolean,
    /** After today: nothing to show, and nothing to open. */
    val isFuture: Boolean = false,
    /** What the day's check-ins alone say (their latest), even when the user set the day mood. */
    val checkinMood: Int? = null,
)

object DayOverviewBuilder {
    /** Inputs must already be for [date]; this is enforced, not filtered. */
    fun build(
        date: LocalDate,
        entries: List<EntryEntity>,
        checkins: List<MoodCheckinEntity>,
        dayMood: DayMoodEntity?,
    ): DayOverview {
        require(entries.all { it.date == date }) { "All entries must be dated $date" }
        require(checkins.all { it.date == date }) { "All check-ins must be dated $date" }
        require(dayMood == null || dayMood.date == date) { "Day mood must be dated $date" }
        return DayOverview(
            date = date,
            entryCount = entries.size,
            moodLevel = MoodResolver.resolveDayMood(checkins, dayMood),
            isExplicit = dayMood != null,
            checkinMood = MoodResolver.resolveDayMood(checkins, null),
        )
    }
}
