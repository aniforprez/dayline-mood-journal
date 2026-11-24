package com.dayline.app.ui.mood

import androidx.annotation.StringRes
import com.dayline.app.R

/** One of the five mood levels: its number (1..5), its emoji and the string resource naming it. */
data class MoodLevel(
    val level: Int,
    val emoji: String,
    @StringRes val nameRes: Int,
)

object MoodLevels {
    val all =
        listOf(
            MoodLevel(1, "😞", R.string.mood_very_low),
            MoodLevel(2, "😕", R.string.mood_low),
            MoodLevel(3, "😐", R.string.mood_okay),
            MoodLevel(4, "🙂", R.string.mood_good),
            MoodLevel(5, "🤩", R.string.mood_great),
        )

    fun of(level: Int): MoodLevel? = all.firstOrNull { it.level == level }
}
