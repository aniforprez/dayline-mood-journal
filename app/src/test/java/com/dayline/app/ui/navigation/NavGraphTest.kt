package com.dayline.app.ui.navigation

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
    fun parameterisedRoutesOfOtherDestinationsStayHidden() {
        assertFalse(showsBottomBar("${Routes.DAY}/{date}"))
        assertFalse(showsBottomBar("${Routes.EDITOR}?entryId={id}"))
    }
}
