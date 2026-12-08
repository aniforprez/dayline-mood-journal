package com.dayline.app.ui.quickmood

import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.DaylineApp
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class QuickMoodSheetTest {
    @get:Rule
    val sheetRule = createComposeRule()

    @Test
    fun showsTheFiveFacesAndNothingFromTheJournalInABottomSheet() {
        sheetRule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { QuickMoodDrawer(onMood = {}, onDismiss = {}) }
        }
        sheetRule.onNodeWithTag("quickMoodSheet").assertIsDisplayed()
        sheetRule.onNodeWithText("How are you feeling?").assertIsDisplayed()
        // A bottom sheet and not a centred dialog: it lies in the lower half of the screen.
        val screenHeight =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.resources.displayMetrics.heightPixels
        val top =
            sheetRule
                .onNodeWithTag("quickMoodSheet")
                .fetchSemanticsNode()
                .positionOnScreen.y
        assertTrue("sheet top $top of $screenHeight", top > screenHeight / 2f)
        sheetRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertCountEquals(5)
        listOf("Very low", "Low", "Okay", "Good", "Great").forEach {
            sheetRule.onNodeWithContentDescription(it).assertExists()
        }
        sheetRule.assertNoEmoji()
    }

    @Test
    fun tappingAFaceReportsItsLevel() {
        val levels = mutableListOf<Int>()
        sheetRule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                QuickMoodDrawer(onMood = { levels += it }, onDismiss = {})
            }
        }
        sheetRule.onNodeWithContentDescription("Good").performClick()
        assertEquals(listOf(4), levels)
    }
}

/** Runs the real activity against the app's own database and removes what it added. */
class QuickMoodActivityTest {
    @get:Rule
    val rule = createAndroidComposeRule<QuickMoodActivity>()

    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services
    private val repository = services.repository
    private val before = runBlocking { repository.allCheckinsOnce().map { it.id }.toSet() }

    private fun added() = runBlocking { repository.allCheckinsOnce().filter { it.id !in before } }

    /** The sheet is drawn only once the settings have loaded, a moment after the activity starts. */
    private fun awaitSheet() =
        rule.waitUntil(TIMEOUT_MILLIS) {
            rule.onAllNodesWithContentDescription("Good").fetchSemanticsNodes().isNotEmpty()
        }

    private fun closed() = rule.activityRule.scenario.state == Lifecycle.State.DESTROYED

    @After
    fun cleanUp() {
        added().forEach { runBlocking { repository.deleteCheckinById(it.id) } }
    }

    @Test
    fun tappingAFaceAddsOneCheckinForNowAndClosesWithoutSettingTheDayMood() {
        val today = LocalDate.now(services.clock)
        val moodBefore = runBlocking { services.database.dayMoodDao().get(today) }
        awaitSheet()
        rule.onNodeWithContentDescription("Good").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { added().isNotEmpty() }
        val checkin = added().single()
        assertEquals(4, checkin.level)
        assertEquals(today, checkin.date)
        assertEquals(moodBefore, runBlocking { services.database.dayMoodDao().get(today) })
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
    }

    @Test
    fun aSecondTapBeforeTheSheetClosesDoesNotAddAnother() {
        // Both taps land before the first write finishes, as two quick taps do.
        awaitSheet()
        val good = rule.onNodeWithContentDescription("Good")
        val great = rule.onNodeWithContentDescription("Great")
        rule.runOnUiThread {
            val taps = listOf(good, great).map { it.fetchSemanticsNode().config[SemanticsActions.OnClick].action }
            taps.forEach { it?.invoke() }
        }
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertEquals(listOf(4), added().map { it.level })
    }

    @Test
    fun backClosesWithoutWriting() {
        awaitSheet()
        // A system Back goes to the sheet's window; a few tries, as one can land while the window is settling.
        repeat(BACKS_TO_DISMISS) {
            if (!closed()) {
                InstrumentationRegistry
                    .getInstrumentation()
                    .uiAutomation
                    .executeShellCommand("input keyevent KEYCODE_BACK")
                    .close()
                Thread.sleep(BACK_SETTLE_MILLIS)
            }
        }
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertTrue(added().isEmpty())
    }

    @Test
    fun aTapOutsideClosesWithoutWriting() {
        awaitSheet()
        // A system tap is lost while the window is still being placed, unlike the in-process taps above.
        Thread.sleep(SETTLE_MILLIS)
        // A real tap on the scrim: high on the screen, well above the small sheet at the bottom.
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor
            .AutoCloseInputStream(uiAutomation.executeShellCommand("input tap $OUTSIDE_X $OUTSIDE_Y"))
            .use { it.readBytes() }
        rule.waitUntil(TIMEOUT_MILLIS) { closed() }
        assertTrue(added().isEmpty())
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val SETTLE_MILLIS = 1_500L
        const val BACK_SETTLE_MILLIS = 600L
        const val BACKS_TO_DISMISS = 3
        const val OUTSIDE_X = 540
        const val OUTSIDE_Y = 400
    }
}
