package com.dayline.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class DateHeaderPartsTest {
    private val friday = LocalDate.of(2026, 11, 27)

    @Test
    fun englishHasTheDayNumberWeekdayAndMonthWithYear() {
        val parts = dateHeaderParts(friday, Locale.US)
        assertEquals("27", parts.day)
        assertEquals("Friday", parts.weekday)
        assertEquals("November 2026", parts.monthYear)
    }

    @Test
    fun theWeekdayAndMonthFollowTheLocale() {
        val parts = dateHeaderParts(friday, Locale.GERMANY)
        assertEquals("27", parts.day)
        assertEquals("Freitag", parts.weekday)
        assertEquals("November 2026", parts.monthYear)
        assertEquals("vendredi", dateHeaderParts(friday, Locale.FRANCE).weekday)
        assertEquals("novembre 2026", dateHeaderParts(friday, Locale.FRANCE).monthYear)
    }

    @Test
    fun monthAndYearFollowTheLocalesOrder() {
        assertEquals("2026年11月", dateHeaderParts(friday, Locale.JAPAN).monthYear)
    }

    @Test
    fun theDayNumberUsesTheLocalesDigits() {
        val arabic = dateHeaderParts(friday, Locale.forLanguageTag("ar-EG-u-nu-arab"))
        assertEquals("٢٧", arabic.day)
    }
}
