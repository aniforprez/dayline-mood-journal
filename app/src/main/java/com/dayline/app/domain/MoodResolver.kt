package com.dayline.app.domain

import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.MoodCheckinEntity

object MoodResolver {
    /**
     * Explicit day mood wins; otherwise the latest check-in of the day.
     * "Latest" is the highest time, ties broken by the highest id (written later).
     */
    fun resolveDayMood(
        checkins: List<MoodCheckinEntity>,
        dayMood: DayMoodEntity?,
    ): Int? =
        dayMood?.level
            ?: checkins.maxWithOrNull(compareBy<MoodCheckinEntity> { it.time }.thenBy { it.id })?.level
}
