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
        listOf(Routes.DAY, Routes.SEARCH, Routes.LOCK, Routes.ONBOARDING)
            .forEach { assertFalse(it, showsBottomBar(it)) }
    }

    @Test
    fun bottomBarHiddenWithoutARoute() {
        assertFalse(showsBottomBar(null))
        assertFalse(showsBottomBar("unknown"))
    }

    @Test
    fun theDayRouteCarriesTheIsoDate() {
        val date = java.time.LocalDate.of(2026, 11, 20)
        assertEquals("day/2026-11-20", Routes.day(date))
        assertEquals("day/{date}", Routes.DAY_PATTERN)
    }

    @Test
    fun tabsFadeIntoEachOther() {
        assertEquals(PageMotion.FADE, pageMotion(Routes.HOME, Routes.CALENDAR, pop = false))
        assertEquals(PageMotion.FADE, pageMotion(Routes.CALENDAR, Routes.HOME, pop = true))
        assertEquals(PageMotion.FADE, pageMotion(Routes.MOOD, Routes.SETTINGS, pop = false))
    }

    @Test
    fun aDetailPageSlidesInFromAnyPage() {
        assertEquals(PageMotion.PUSH, pageMotion(Routes.HOME, Routes.DAY_PATTERN, pop = false))
        assertEquals(PageMotion.PUSH, pageMotion(Routes.CALENDAR, Routes.DAY_PATTERN, pop = false))
        assertEquals(PageMotion.PUSH, pageMotion(Routes.SEARCH, Routes.DAY_PATTERN, pop = false))
        assertEquals(PageMotion.PUSH, pageMotion(Routes.HOME, Routes.SEARCH, pop = false))
    }

    @Test
    fun goingBackFromADetailPageSlidesItOut() {
        assertEquals(PageMotion.POP, pageMotion(Routes.DAY_PATTERN, Routes.HOME, pop = true))
        assertEquals(PageMotion.POP, pageMotion(Routes.DAY_PATTERN, Routes.SEARCH, pop = true))
        assertEquals(PageMotion.POP, pageMotion(Routes.SEARCH, Routes.HOME, pop = true))
    }

    @Test
    fun onboardingAndUnknownRoutesFade() {
        assertEquals(PageMotion.FADE, pageMotion(Routes.ONBOARDING, Routes.HOME, pop = false))
        assertEquals(PageMotion.FADE, pageMotion(null, null, pop = false))
        assertEquals(PageMotion.FADE, pageMotion(null, Routes.HOME, pop = true))
    }

    @Test
    fun parameterisedRoutesOfOtherDestinationsStayHidden() {
        assertFalse(showsBottomBar(Routes.DAY_PATTERN))
        assertFalse(showsBottomBar("${Routes.DAY}/{date}"))
    }
}
