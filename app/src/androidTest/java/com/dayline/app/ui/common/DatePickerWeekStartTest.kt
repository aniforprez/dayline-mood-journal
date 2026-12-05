package com.dayline.app.ui.common

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.dayline.app.ui.calendar.LocalWeekStart
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.WeekStart
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** The date picker takes its first weekday from the week start setting, whatever the phone's locale says. */
class DatePickerWeekStartTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(weekStart: WeekStart) {
        rule.setContent {
            CompositionLocalProvider(LocalWeekStart provides weekStart) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    DatePickerDialog(
                        initial = LocalDate.of(2026, 11, 23),
                        maxDate = LocalDate.of(2026, 11, 30),
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }
    }

    private fun left(weekday: String) =
        rule
            .onNodeWithContentDescription(weekday)
            .fetchSemanticsNode()
            .positionInRoot.x

    @Test
    fun mondayComesBeforeSundayWithAMondayStart() {
        show(WeekStart.MONDAY)
        assertTrue(left("Monday") < left("Sunday"))
    }

    @Test
    fun sundayComesBeforeMondayWithASundayStart() {
        show(WeekStart.SUNDAY)
        assertTrue(left("Sunday") < left("Monday"))
    }
}
