package com.dayline.app.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MorphDestinationTest {
    private val today = LocalDate.of(2026, 11, 23)
    private val other = LocalDate.of(2026, 11, 20)

    private fun shows(
        route: String?,
        entryDate: LocalDate,
        dateArg: String? = null,
        calendarSelected: LocalDate? = null,
    ) = morphDestinationShows(route, dateArg, calendarSelected, entryDate, today)

    @Test
    fun homeShowsOnlyTodaysEntries() {
        assertTrue(shows(Routes.HOME, today))
        assertFalse(shows(Routes.HOME, other))
    }

    @Test
    fun aDayShowsEntriesOfItsOwnDate() {
        assertTrue(shows(Routes.DAY_PATTERN, other, dateArg = other.toString()))
        assertFalse(shows(Routes.DAY_PATTERN, today, dateArg = other.toString()))
    }

    @Test
    fun aMalformedOrFutureDayDateMeansToday() {
        assertTrue(shows(Routes.DAY_PATTERN, today, dateArg = "oops"))
        assertTrue(shows(Routes.DAY_PATTERN, today, dateArg = "2999-01-01"))
        assertFalse(shows(Routes.DAY_PATTERN, other, dateArg = "oops"))
    }

    @Test
    fun theCalendarShowsTheSelectedDateOnly() {
        assertTrue(shows(Routes.CALENDAR, other, calendarSelected = other))
        assertFalse(shows(Routes.CALENDAR, today, calendarSelected = other))
        assertFalse(shows(Routes.CALENDAR, other, calendarSelected = null))
    }

    @Test
    fun otherScreensNeverShowAnEntryCard() {
        listOf(Routes.MOOD, Routes.SETTINGS, Routes.SEARCH, null).forEach {
            assertFalse(it.toString(), shows(it, today, calendarSelected = today))
        }
    }
}
