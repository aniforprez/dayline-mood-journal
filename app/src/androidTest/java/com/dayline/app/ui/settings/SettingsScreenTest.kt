package com.dayline.app.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var themeMode: ThemeMode? = null
    private var colorTheme: ColorTheme? = null
    private var timelineOrder: TimelineOrder? = null
    private var weekStart: WeekStart? = null
    private var reminder: Int? = -1
    private var exported = false
    private var imported = false

    private var testReminders = 0
    private var lockEnabled: Boolean? = null
    private var relockAfter: RelockAfter? = null

    private fun show(
        state: SettingsUi,
        debug: Boolean = false,
        lockAvailable: Boolean = true,
    ) {
        rule.setContent {
            DaylineTheme(themeMode = ThemeMode.LIGHT, colorTheme = ColorTheme.DAYLINE) {
                SettingsContent(
                    state,
                    SettingsActions(
                        onReminder = { reminder = it },
                        onThemeMode = { themeMode = it },
                        onColorTheme = { colorTheme = it },
                        onTimelineOrder = { timelineOrder = it },
                        onWeekStart = { weekStart = it },
                        onImport = { imported = true },
                        onExport = { exported = true },
                        onSendTestReminder = if (debug) ({ testReminders++ }) else null,
                        onLockEnabled = { lockEnabled = it },
                        onRelockAfter = { relockAfter = it },
                    ),
                    version = "9.9.9",
                    lockAvailable = lockAvailable,
                )
            }
        }
    }

    private fun scrollTo(text: String) {
        rule.onNodeWithTag("settingsList").performScrollToNode(hasText(text))
    }

    @Test
    fun aDebugBuildOffersATestReminderThatSendsOne() {
        show(SettingsUi(), debug = true)
        scrollTo("Send a test reminder")
        rule.onNodeWithTag("testReminderRow").performClick()
        assertEquals(1, testReminders)
    }

    @Test
    fun aReleaseBuildHasOnlyTheUsualRows() {
        show(SettingsUi())
        scrollTo("9.9.9")
        rule.onNodeWithTag("testReminderRow").assertDoesNotExist()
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
    fun choosingTheWeekStartFromTheDropdown() {
        show(SettingsUi(weekStart = WeekStart.SYSTEM, colorThemes = listOf(ColorTheme.DAYLINE)))
        scrollTo("Week starts on")
        rule.onNodeWithTag("weekStart").assertTextContains("Phone's setting", substring = true).performClick()
        rule.onNodeWithText("Monday").assertIsDisplayed()
        rule.onNodeWithText("Sunday").assertIsDisplayed()
        rule.onNodeWithText("Monday").performClick()
        assertEquals(WeekStart.MONDAY, weekStart)
    }

    @Test
    fun aDropdownMenuOpensInsetFromTheScreenEdgeAndTheRowShowsAnArrow() {
        show(SettingsUi(themeMode = ThemeMode.LIGHT, colorThemes = listOf(ColorTheme.DAYLINE)))
        // The row merges its children into one node, so the arrow is only in the unmerged tree.
        rule.onNodeWithTag("themeModeArrow", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("themeMode").performClick()
        // A popup is a window of its own, so its place is read on the screen, not in the root's coordinates.
        val firstItem = rule.onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction()).onFirst()
        val left = firstItem.fetchSemanticsNode().positionOnScreen.x
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val minLeft = 16 * context.resources.displayMetrics.density
        assertTrue("the menu starts $left px in, wanted at least $minLeft", left >= minLeft - 1f)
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

    /** Runs [block] with the phone's 12/24-hour switch set to [value] ("12" or "24"), then puts the old value back. */
    private fun withHourSwitch(
        value: String,
        block: () -> Unit,
    ) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

        fun shell(command: String): String =
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(automation.executeShellCommand(command))
                .use { it.readBytes().decodeToString().trim() }
        val previous = shell("settings get system time_12_24")
        shell("settings put system time_12_24 $value")
        try {
            block()
        } finally {
            if (previous ==
                "null"
            ) {
                shell("settings delete system time_12_24")
            } else {
                shell("settings put system time_12_24 $previous")
            }
        }
    }

    @Test
    fun theReminderTimeFollowsThePhonesTwelveHourSwitch() =
        withHourSwitch("12") {
            show(SettingsUi(reminderMinuteOfDay = 21 * 60))
            // The space before PM is a narrow no-break space on recent Android, so the two parts are checked apart.
            rule
                .onNodeWithTag(
                    "reminderRow",
                ).assertTextContains("9:00", substring = true)
                .assertTextContains("PM", substring = true)
        }

    @Test
    fun theReminderTimeFollowsThePhonesTwentyFourHourSwitch() =
        withHourSwitch("24") {
            show(SettingsUi(reminderMinuteOfDay = 21 * 60))
            rule.onNodeWithTag("reminderRow").assertTextContains("21:00", substring = true)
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
    fun turningTheLockOnOnlyChangesTheSetting() {
        show(SettingsUi())
        scrollTo("App lock")
        rule.onNodeWithTag("appLockRow").assertIsOff()
        rule.onNodeWithTag("appLockRow").performClick()
        assertEquals(true, lockEnabled)
        // No prompt or lock screen: only the setting changed.
        rule.onNodeWithTag("lockScreen").assertDoesNotExist()
    }

    @Test
    fun theRelockPeriodShowsOnlyWhileTheLockIsOn() {
        show(SettingsUi(lockEnabled = false))
        scrollTo("App lock")
        rule.onNodeWithTag("relockRow").assertDoesNotExist()
    }

    @Test
    fun theRelockPeriodIsASingleChoiceDialog() {
        show(SettingsUi(lockEnabled = true, relockAfter = RelockAfter.FIVE_MINUTES))
        scrollTo("Re-lock after")
        rule.onNodeWithTag("appLockRow").assertIsOn()
        rule.onNodeWithTag("relockRow").assertTextContains("After 5 minutes").performClick()
        rule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertCountEquals(RelockAfter.entries.size)
        rule.onNodeWithTag("relockDialog").assertIsDisplayed()
        rule.onNodeWithText("Immediately").assertExists()
        rule.onNodeWithText("After 15 minutes").assertExists()
        rule.onNodeWithText("Only when the app restarts").performClick()
        assertEquals(RelockAfter.APP_RESTART, relockAfter)
        rule.onNodeWithTag("relockDialog").assertDoesNotExist()
    }

    @Test
    fun withoutAScreenLockTheLockStaysOffAndSaysWhy() {
        show(SettingsUi(lockEnabled = true), lockAvailable = false)
        scrollTo("App lock")
        rule.onNodeWithTag("appLockRow").assertIsOff()
        rule.onNodeWithTag("appLockRow").assertIsNotEnabled()
        rule.onNodeWithText("Set a screen lock on your phone to use this.").assertExists()
        rule.onNodeWithTag("relockRow").assertDoesNotExist()
        rule.onNodeWithTag("appLockRow").performClick()
        assertEquals(null, lockEnabled)
    }
}
