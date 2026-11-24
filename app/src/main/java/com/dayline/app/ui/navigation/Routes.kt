package com.dayline.app.ui.navigation

import java.time.LocalDate

/** Route names for every destination in the app. Parameterised routes are refined by later tasks. */
object Routes {
    const val HOME = "home"
    const val CALENDAR = "calendar"
    const val MOOD = "mood"
    const val SETTINGS = "settings"
    const val DAY = "day"
    const val EDITOR = "editor"
    const val SEARCH = "search"
    const val LOCK = "lock"
    const val IMPORT = "import"
    const val EXPORT = "export"
    const val ONBOARDING = "onboarding"

    /** Name of the ISO-8601 date argument of [DAY_PATTERN] and [EDITOR_PATTERN]. */
    const val ARG_DATE = "date"
    const val DAY_PATTERN = "$DAY/{$ARG_DATE}"
    const val EDITOR_PATTERN = "$EDITOR/{$ARG_DATE}"

    fun day(date: LocalDate): String = "$DAY/$date"

    fun editor(date: LocalDate): String = "$EDITOR/$date"
}
