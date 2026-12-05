package com.dayline.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.data.backup.ImportResult
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ImportDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private var confirmed = 0
    private var dismissed = 0

    private fun show(state: ImportState) {
        rule.setContent {
            DaylineTheme(themeMode = ThemeMode.LIGHT, colorTheme = ColorTheme.DAYLINE) {
                ImportDialog(state, onConfirm = { confirmed++ }, onDismiss = { dismissed++ })
            }
        }
    }

    @Test
    fun theConfirmShowsTheCountsAndImportAndCancelButtons() {
        val counts = ImportResult(entries = 812, checkins = 640, dayMoods = 30, duplicates = 12, skipped = 2)
        show(ImportState.Confirm(counts))

        rule
            .onNodeWithText("Add 812 entries, 640 check-ins, 30 day moods · 12 already here · 2 invalid")
            .assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Import", substring = false).assertExists()
        rule.onNodeWithTag("importConfirm").performClick()
        assertEquals(1, confirmed)
        rule.onNodeWithTag("importCancel").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun oneOfEachIsSingular() {
        show(ImportState.Confirm(ImportResult(entries = 1, checkins = 1, dayMoods = 1, duplicates = 0, skipped = 0)))

        rule.onNodeWithText("Add 1 entry, 1 check-in, 1 day mood").assertIsDisplayed()
    }

    @Test
    fun withNothingNewTheDialogSaysSoAndOffersOnlyOk() {
        show(ImportState.Confirm(ImportResult(entries = 0, checkins = 0, dayMoods = 0, duplicates = 12, skipped = 0)))

        rule.onNodeWithText("Nothing new to add · 12 already here").assertIsDisplayed()
        rule.onNodeWithTag("importConfirm").assertDoesNotExist()
        rule.onNodeWithTag("importCancel").assertDoesNotExist()
        rule.onNodeWithTag("importOk").performClick()
        assertEquals(0, confirmed)
        assertEquals(1, dismissed)
    }

    @Test
    fun anErrorShowsItsMessageAndOk() {
        show(ImportState.Failed(ImportError.NOT_A_BACKUP))

        rule.onNodeWithText("This file isn't a Dayline backup").assertIsDisplayed()
        rule.onNodeWithTag("importOk").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun theSnackbarMessagesCountWhatWasDone() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        assertEquals("Exported 1 entry", backupMessage(resources, BackupEvent.Exported(1)))
        assertEquals("Exported 812 entries", backupMessage(resources, BackupEvent.Exported(812)))
        assertEquals("Couldn't save the backup", backupMessage(resources, BackupEvent.ExportFailed))
        val added = ImportResult(entries = 3, checkins = 0, dayMoods = 1, duplicates = 4, skipped = 0)
        assertEquals("Added 3 entries, 1 day mood", backupMessage(resources, BackupEvent.Imported(added)))
    }

    @Test
    fun readingShowsAProgressDialogWithNoButtons() {
        show(ImportState.Reading)

        rule.onNodeWithTag("importProgress").assertIsDisplayed()
        rule.onNodeWithText("Reading backup…").assertIsDisplayed()
        rule.onNodeWithTag("importOk").assertDoesNotExist()
        rule.onNodeWithTag("importConfirm").assertDoesNotExist()
    }

    @Test
    fun importingShowsAProgressDialog() {
        show(ImportState.Importing)

        rule.onNodeWithTag("importProgress").assertIsDisplayed()
        rule.onNodeWithText("Importing…").assertIsDisplayed()
    }

    @Test
    fun nothingShowsWhileIdle() {
        show(ImportState.Idle)

        rule.onNodeWithTag("importProgress").assertDoesNotExist()
        rule.onNodeWithTag("importOk").assertDoesNotExist()
    }
}
