package com.dayline.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class PageSlideTest {
    private val tabs = listOf(Routes.HOME, Routes.CALENDAR, Routes.MOOD, Routes.SETTINGS)

    @Test
    fun tabsAreNumberedInTheOrderOfTheBar() {
        assertEquals(listOf(0, 1, 2, 3), tabs.map { tabIndex(it) })
        assertEquals(null, tabIndex(Routes.DAY_PATTERN))
        assertEquals(null, tabIndex(Routes.SEARCH))
        assertEquals(null, tabIndex(null))
    }

    @Test
    fun aTabToTheRightComesInFromTheRight() {
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.HOME, Routes.CALENDAR, pop = false))
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.HOME, Routes.SETTINGS, pop = false))
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.MOOD, Routes.SETTINGS, pop = false))
    }

    @Test
    fun aTabToTheLeftComesInFromTheLeft() {
        assertEquals(PageSlide.BACKWARD, pageSlide(Routes.CALENDAR, Routes.HOME, pop = false))
        assertEquals(PageSlide.BACKWARD, pageSlide(Routes.SETTINGS, Routes.CALENDAR, pop = false))
    }

    @Test
    fun theDirectionBetweenTabsIsTheSameWhetherTheNavigationPopsOrNot() {
        // Picking a tab to the left pops the back stack down to the start tab; it must still slide from the left.
        for (from in tabs) {
            for (to in tabs.filter { it != from }) {
                assertEquals(
                    "$from to $to",
                    pageSlide(from, to, pop = false),
                    pageSlide(from, to, pop = true),
                )
            }
        }
    }

    @Test
    fun dayAndSearchPushInFromTheRightAndPopOutToTheRight() {
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.HOME, Routes.DAY_PATTERN, pop = false))
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.HOME, Routes.SEARCH, pop = false))
        assertEquals(PageSlide.FORWARD, pageSlide(Routes.SEARCH, Routes.DAY_PATTERN, pop = false))
        assertEquals(PageSlide.BACKWARD, pageSlide(Routes.DAY_PATTERN, Routes.HOME, pop = true))
        assertEquals(PageSlide.BACKWARD, pageSlide(Routes.SEARCH, Routes.HOME, pop = true))
        assertEquals(PageSlide.BACKWARD, pageSlide(Routes.DAY_PATTERN, Routes.SEARCH, pop = true))
    }
}
