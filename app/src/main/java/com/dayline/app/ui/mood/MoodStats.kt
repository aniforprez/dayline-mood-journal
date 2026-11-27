package com.dayline.app.ui.mood

import com.dayline.app.data.db.DayMoodEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.domain.MoodResolver
import java.time.LocalDate

private const val LEVELS = 5

/** The effective mood of every day that has one: the day mood the user set, else the day's latest check-in. */
fun effectiveMoods(
    checkins: List<MoodCheckinEntity>,
    dayMoods: List<DayMoodEntity>,
): Map<LocalDate, Int> {
    val checkinsByDate = checkins.groupBy { it.date }
    val moodByDate = dayMoods.associateBy { it.date }
    val levels = mutableMapOf<LocalDate, Int>()
    for (date in checkinsByDate.keys + moodByDate.keys) {
        val level = MoodResolver.resolveDayMood(checkinsByDate[date].orEmpty(), moodByDate[date])
        if (level != null) levels[date] = level
    }
    return levels
}

/**
 * The days in a row that have a mood, ending today, or ending yesterday while today has none yet (the day is not
 * over, so it does not break the run). Days after [today] are ignored.
 */
fun moodRun(
    daysWithMood: Set<LocalDate>,
    today: LocalDate,
): Int {
    var day = if (today in daysWithMood) today else today.minusDays(1)
    var run = 0
    while (day in daysWithMood) {
        run++
        day = day.minusDays(1)
    }
    return run
}

/** How many days have each level, index 0 for level 1 to index 4 for level 5. Counts only, never an average. */
fun moodMix(levels: Collection<Int>): List<Int> = List(LEVELS) { index -> levels.count { it == index + 1 } }
