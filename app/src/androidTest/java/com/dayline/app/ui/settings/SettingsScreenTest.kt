package com.dayline.app.ui.settings

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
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
                        onColorTheme = {},
                        onTimelineOrder = {},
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
    fun choosingAThemeAndTheSelectedOptionShow() {
        show(SettingsUi(themeMode = ThemeMode.LIGHT, colorThemes = listOf(ColorTheme.DAYLINE)))
        rule.onNodeWithText("Light").assertIsSelected()
        rule.onNodeWithText("Dark").performClick()
        assertEquals(ThemeMode.DARK, themeMode)
    }

    @Test
    fun wallpaperIsAbsentWhenNotOffered() {
        show(SettingsUi(colorThemes = listOf(ColorTheme.DAYLINE)))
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
