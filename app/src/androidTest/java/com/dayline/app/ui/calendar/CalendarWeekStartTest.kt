package com.dayline.app.ui.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.WeekStart
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Rule
import org.junit.Test

private const val HEADER = "weekdayHeader"
private const val LOAD_TIMEOUT_MILLIS = 10_000L

/** The real route, with the setting provided the way MainActivity provides it. */
class CalendarWeekStartTest {
    @get:Rule
    val rule = createComposeRule()

    private fun showMonth(weekStart: WeekStart) {
        rule.setContent {
            CompositionLocalProvider(LocalWeekStart provides weekStart) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    CalendarRoute(onOpenDay = {}, onOpenEntry = {}, onNewEntry = {}, onSelectedChange = {})
                }
            }
        }
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            rule.onAllNodes(hasTestTag(HEADER), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun firstHeader() = rule.onNodeWithTag(HEADER, useUnmergedTree = true).onChildren().onFirst()

    @Test
    fun aMondayStartPutsMondayInTheFirstColumn() {
        showMonth(WeekStart.MONDAY)
        firstHeader().assertTextEquals("M")
    }

    @Test
    fun aSundayStartPutsSundayInTheFirstColumn() {
        showMonth(WeekStart.SUNDAY)
        firstHeader().assertTextEquals("S")
    }
}
