package com.dayline.app.ui.day

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dayline.app.data.DeletedEntry
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class DeletionSnackbarsTest {
    @get:Rule
    val rule = createComposeRule()

    private val day = LocalDate.of(2026, 11, 23)
    private val first = DeletedItem.Checkin(MoodCheckinEntity(1, day, LocalTime.of(7, 0), 3))
    private val second = DeletedItem.Checkin(MoodCheckinEntity(2, day, LocalTime.of(8, 0), 4))
    private val third =
        DeletedItem.Entry(
            DeletedEntry(EntryEntity(3, day, LocalTime.of(9, 0), "x", Instant.EPOCH, Instant.EPOCH), checkinId = null),
        )

    /** What the view model holds: Undo and a dismissal remove from it, as the real ones do. */
    private var pending by mutableStateOf(emptyList<DeletedItem>())
    private val undone = mutableListOf<DeletedItem>()
    private val dismissed = mutableListOf<DeletedItem>()
    private var visible by mutableStateOf(true)

    private fun show() {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                if (visible) {
                    val host = remember { SnackbarHostState() }
                    DeletionSnackbars(
                        pending = pending,
                        snackbarHostState = host,
                        onUndo = {
                            undone += it
                            pending = pending - it
                        },
                        onDismiss = {
                            dismissed += it
                            pending = pending - it
                        },
                    )
                    SnackbarHost(host)
                }
            }
        }
    }

    @Test
    fun aNewDeletionReplacesTheBarAtOnceAndCommitsTheOlderOne() {
        pending = listOf(first)
        show()
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()

        pending = pending + second
        pending = pending + third
        rule.waitUntil { dismissed.size == 2 }
        rule.waitForIdle()

        assertEquals(listOf<DeletedItem>(first, second), dismissed)
        assertEquals(emptyList<DeletedItem>(), undone)
        // One bar, for the newest.
        rule.onAllNodesWithText("Undo").assertCountEquals(1)
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        rule.onAllNodesWithText("Check-in deleted").assertCountEquals(0)
    }

    @Test
    fun undoRestoresOnlyTheNewest() {
        pending = listOf(first)
        show()
        pending = pending + second
        rule.waitUntil { dismissed.size == 1 }
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()

        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil { undone.isNotEmpty() }
        rule.waitForIdle()

        assertEquals(listOf<DeletedItem>(second), undone)
        assertEquals(listOf<DeletedItem>(first), dismissed)
        assertEquals(emptyList<DeletedItem>(), pending)
        rule.onAllNodesWithText("Undo").assertCountEquals(0)
    }

    @Test
    fun theBarIsShortAndTimesOutIntoACommit() {
        pending = listOf(first)
        show()
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()
        // Short is 4 seconds; Long would still be showing at 5.
        rule.mainClock.advanceTimeBy(SHORT_PLUS_MILLIS)
        rule.waitForIdle()
        assertEquals(listOf<DeletedItem>(first), dismissed)
    }

    @Test
    fun leavingTheScreenCommitsNothingAndComingBackShowsTheBarAgain() {
        pending = listOf(first)
        show()
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()
        visible = false
        rule.waitForIdle()
        visible = true
        rule.onNodeWithText("Check-in deleted").assertIsDisplayed()
        assertEquals(emptyList<DeletedItem>(), dismissed)
        assertEquals(listOf<DeletedItem>(first), pending)
    }

    private companion object {
        const val SHORT_PLUS_MILLIS = 5_000L
    }
}
