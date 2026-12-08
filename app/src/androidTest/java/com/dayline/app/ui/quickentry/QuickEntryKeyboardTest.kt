package com.dayline.app.ui.quickentry

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class QuickEntryKeyboardTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theKeyboardIsShownOnlyOnceTheSheetHasFinishedOpening() {
        var shown = false
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() {
                    shown = true
                }

                override fun hide() = Unit
            }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                QuickEntryDrawer(initialText = "", onSave = {}, onMore = {}, onDraft = {}, onDismiss = {})
            }
        }
        // A few frames into the opening animation the sheet is still on its way up.
        repeat(FRAMES_MID_ANIMATION) { rule.mainClock.advanceTimeByFrame() }
        assertFalse("keyboard shown while the sheet was still opening", shown)
        rule.mainClock.autoAdvance = true
        rule.waitUntil(TIMEOUT_MILLIS) { shown }
        assertTrue(shown)
    }

    private companion object {
        const val FRAMES_MID_ANIMATION = 3
        const val TIMEOUT_MILLIS = 5_000L
    }
}
