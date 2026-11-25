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

    /** Name of the entry ID argument of [EDITOR_ENTRY_PATTERN]. */
    const val ARG_ENTRY_ID = "entryId"
    const val EDITOR_ENTRY_PATTERN = "$EDITOR/entry/{$ARG_ENTRY_ID}"

    fun day(date: LocalDate): String = "$DAY/$date"

    /** The editor for a new entry on [date]. */
    fun editor(date: LocalDate): String = "$EDITOR/$date"

    /** The editor for the existing entry [entryId]. */
    fun editorEntry(entryId: Long): String = "$EDITOR/entry/$entryId"
}
