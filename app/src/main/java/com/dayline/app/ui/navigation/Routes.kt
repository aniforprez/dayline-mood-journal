package com.dayline.app.ui.navigation

import java.time.LocalDate

/**
 * Route names for every destination in the app. Parameterised routes are refined by later tasks. The entry editor
 * has no route: it is a drawer over the current screen (`EditorDrawer`).
 */
object Routes {
    const val HOME = "home"
    const val CALENDAR = "calendar"
    const val MOOD = "mood"
    const val SETTINGS = "settings"
    const val DAY = "day"
    const val SEARCH = "search"
    const val LOCK = "lock"
    const val IMPORT = "import"
    const val EXPORT = "export"
    const val ONBOARDING = "onboarding"

    /** Name of the ISO-8601 date argument of [DAY_PATTERN]. */
    const val ARG_DATE = "date"
    const val DAY_PATTERN = "$DAY/{$ARG_DATE}"

    fun day(date: LocalDate): String = "$DAY/$date"
}
