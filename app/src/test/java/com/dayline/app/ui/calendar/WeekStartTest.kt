package com.dayline.app.ui.calendar

import com.dayline.app.ui.settings.WeekStart
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.util.Locale

class WeekStartTest {
    @Test
    fun mondayAndSundayIgnoreTheLocale() {
        listOf(Locale.US, Locale.UK, Locale.GERMANY).forEach {
            assertEquals(DayOfWeek.MONDAY, WeekStart.MONDAY.firstDay(it))
            assertEquals(DayOfWeek.SUNDAY, WeekStart.SUNDAY.firstDay(it))
        }
    }

    @Test
    fun theSystemSettingFollowsTheLocale() {
        assertEquals(DayOfWeek.SUNDAY, WeekStart.SYSTEM.firstDay(Locale.US))
        assertEquals(DayOfWeek.MONDAY, WeekStart.SYSTEM.firstDay(Locale.UK))
        assertEquals(DayOfWeek.MONDAY, WeekStart.SYSTEM.firstDay(Locale.GERMANY))
    }
}
