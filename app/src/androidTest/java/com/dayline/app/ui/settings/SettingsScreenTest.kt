package com.dayline.app.ui.settings

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var themeMode: ThemeMode? = null
    private var colorTheme: ColorTheme? = null
    private var timelineOrder: TimelineOrder? = null
    private var reminder: Int? = -1
    private var exported = false
    private var imported = false

    private fun show(state: SettingsUi) {
        rule.setContent {
            DaylineTheme(themeMode = ThemeMode.LIGHT, colorTheme = ColorTheme.DAYLINE) {
                SettingsContent(
                    state,
                    SettingsActions(
                        onReminder = { reminder = it },
                        onThemeMode = { themeMode = it },
                        onColorTheme = { colorTheme = it },
                        onTimelineOrder = { timelineOrder = it },
                        onImport = { imported = true },
                        onExport = { exported = true },
                    ),
                    version = "9.9.9",
                )
            }
        }
    }

    private fun scrollTo(text: String) {
        rule.onNodeWithTag("settingsList").performScrollToNode(hasText(text))
    }

    @Test
    fun choosingAThemeFromTheDropdown() {
        show(SettingsUi(themeMode = ThemeMode.LIGHT, colorThemes = listOf(ColorTheme.DAYLINE)))
        rule.onNodeWithTag("themeMode").performClick()
        rule.onNodeWithText("Dark").assertIsDisplayed().performClick()
        assertEquals(ThemeMode.DARK, themeMode)
        rule.onNodeWithText("Dark").assertDoesNotExist()
    }

    @Test
    fun choosingAColorThemeFromTheDropdown() {
        show(SettingsUi(colorTheme = ColorTheme.DAYLINE, colorThemes = ColorTheme.entries))
        rule.onNodeWithTag("colorTheme").performClick()
        rule.onNodeWithText("Wallpaper colors").performClick()
        assertEquals(ColorTheme.WALLPAPER, colorTheme)
    }

    @Test
    fun choosingATimelineOrderFromTheDropdown() {
        show(SettingsUi(timelineOrder = TimelineOrder.OLDEST_FIRST, colorThemes = listOf(ColorTheme.DAYLINE)))
        rule.onNodeWithTag("timelineOrder").performClick()
        rule.onNodeWithText("Newest first").performClick()
        assertEquals(TimelineOrder.NEWEST_FIRST, timelineOrder)
    }

    @Test
    fun theRowsShowTheCurrentValue() {
        show(SettingsUi(themeMode = ThemeMode.LIGHT, colorThemes = listOf(ColorTheme.DAYLINE)))
        rule.onNodeWithTag("themeMode").assertTextContains("Light", substring = true)
        rule.onNodeWithTag("timelineOrder").assertTextContains("Oldest first", substring = true)
    }

    @Test
    fun wallpaperIsAbsentWhenNotOffered() {
        show(SettingsUi(colorTheme = ColorTheme.DAYLINE, colorThemes = listOf(ColorTheme.DAYLINE)))
        rule.onNodeWithTag("colorTheme").performClick()
        rule.onAllNodes(hasText("Dayline") and hasAnyAncestor(isPopup())).assertCountEquals(1)
        rule.onNodeWithText("Wallpaper colors").assertDoesNotExist()
    }

    @Test
    fun reminderOffSetsNull() {
        show(SettingsUi(reminderMinuteOfDay = 21 * 60))
        rule.onNodeWithTag("reminderRow").performClick()
        rule.onNodeWithText("Off").performClick()
        assertEquals(null, reminder)
    }

    @Test
    fun importExportAndVersionRows() {
        show(SettingsUi())
        scrollTo("Export")
        rule.onNodeWithTag("exportRow").performClick()
        rule.onNodeWithTag("importRow").performClick()
        scrollTo("9.9.9")
        rule.onNodeWithText("9.9.9").assertExists()
        assertEquals(true, exported && imported)
    }

    @Test
    fun aboutHasNoDonateRow() {
        show(SettingsUi())
        scrollTo("9.9.9")
        rule.onNodeWithTag("donateRow").assertDoesNotExist()
        rule.onNodeWithText("Donate").assertDoesNotExist()
    }
}
