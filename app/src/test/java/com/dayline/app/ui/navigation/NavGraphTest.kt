package com.dayline.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavGraphTest {
    @Test
    fun bottomBarShowsOnTheFourTabRoutes() {
        listOf(Routes.HOME, Routes.CALENDAR, Routes.MOOD, Routes.SETTINGS).forEach {
            assertTrue(it, showsBottomBar(it))
        }
    }

    @Test
    fun bottomBarHiddenOnEveryOtherRoute() {
        listOf(Routes.DAY, Routes.EDITOR, Routes.SEARCH, Routes.LOCK, Routes.IMPORT, Routes.EXPORT, Routes.ONBOARDING)
            .forEach { assertFalse(it, showsBottomBar(it)) }
    }

    @Test
    fun bottomBarHiddenWithoutARoute() {
        assertFalse(showsBottomBar(null))
        assertFalse(showsBottomBar("unknown"))
    }

    @Test
    fun dateRoutesCarryTheIsoDate() {
        val date = java.time.LocalDate.of(2026, 11, 20)
        assertEquals("day/2026-11-20", Routes.day(date))
        assertEquals("editor/2026-11-20", Routes.editor(date))
        assertEquals("day/{date}", Routes.DAY_PATTERN)
        assertEquals("editor/{date}", Routes.EDITOR_PATTERN)
    }

    @Test
    fun theEntryEditorRouteCarriesTheEntryIdAndHidesTheBottomBar() {
        assertEquals("editor/entry/42", Routes.editorEntry(42))
        assertEquals("editor/entry/{entryId}", Routes.EDITOR_ENTRY_PATTERN)
        assertFalse(showsBottomBar(Routes.EDITOR_ENTRY_PATTERN))
        assertFalse(showsBottomBar(Routes.DAY_PATTERN))
        assertFalse(showsBottomBar(Routes.EDITOR_PATTERN))
    }

    @Test
    fun parameterisedRoutesOfOtherDestinationsStayHidden() {
        assertFalse(showsBottomBar("${Routes.DAY}/{date}"))
        assertFalse(showsBottomBar("${Routes.EDITOR}?entryId={id}"))
    }
}
