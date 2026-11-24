package com.dayline.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime
import java.util.Locale

private fun String.plainSpaces() = replace(' ', ' ').replace(' ', ' ')

/** Formatting must never throw, whatever the locale, the 12/24-hour setting or the Android version. */
@RunWith(RobolectricTestRunner::class)
open class TimeOfDayFormatterSafetyTest {
    @Test
    fun formatsEveryAvailableLocaleInBothClockStylesWithoutThrowing() {
        val locales = Locale.getAvailableLocales().toList() + Locale.forLanguageTag("zh-TW")
        assertTrue(locales.size > 50)
        for (locale in locales) {
            for (is24Hour in listOf(true, false)) {
                val text = TimeOfDayFormatter(locale, is24Hour).format(LocalTime.of(20, 5, 30))
                assertTrue("$locale 24h=$is24Hour -> '$text'", text.isNotBlank())
            }
        }
    }
}

/**
 * The same sweep on older Android versions. Robolectric's ICU stand-in below API 31 returns the raw skeleton from
 * `getBestDateTimePattern`, so only "does not throw" is meaningful there, not the text.
 */
@Config(sdk = [26, 30])
@RunWith(RobolectricTestRunner::class)
class TimeOfDayFormatterLowSdkSafetyTest : TimeOfDayFormatterSafetyTest()

/** What the text looks like, on the default SDK where Robolectric has real ICU data. */
@RunWith(RobolectricTestRunner::class)
class TimeOfDayFormatterTest {
    private val evening = LocalTime.of(20, 5, 30)

    @Test
    fun usesTheDevicesTwelveOrTwentyFourHourSetting() {
        assertEquals("20:05", TimeOfDayFormatter(Locale.US, is24Hour = true).format(evening).plainSpaces())
        assertEquals("8:05 PM", TimeOfDayFormatter(Locale.US, is24Hour = false).format(evening).plainSpaces())
    }

    @Test
    fun followsTheLocaleIncludingTraditionalChineseTwelveHour() {
        val twelve = TimeOfDayFormatter(Locale.forLanguageTag("zh-TW"), is24Hour = false).format(evening)
        val twentyFour = TimeOfDayFormatter(Locale.forLanguageTag("zh-TW"), is24Hour = true).format(evening)
        assertTrue(twelve, twelve.contains("8:05"))
        assertTrue(twentyFour, twentyFour.contains("20:05"))
        assertNotEquals(twelve, twentyFour)
    }

    @Test
    fun midnightAndNoonFormatSensibly() {
        val us = TimeOfDayFormatter(Locale.US, is24Hour = false)
        assertEquals("12:00 AM", us.format(LocalTime.MIDNIGHT).plainSpaces())
        assertEquals("12:00 PM", us.format(LocalTime.NOON).plainSpaces())
    }
}
