package com.dayline.app.shortcut

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.DaylineApp
import com.dayline.app.MainActivity
import com.dayline.app.services
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * The real [MainActivity] against the app's own database. These tests empty the database and set the onboarding
 * flag as each case needs, so they are meant for the emulator and not for a phone with a journal on it.
 */
class NewEntryDeepLinkTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val services = ApplicationProvider.getApplicationContext<DaylineApp>().services
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun givenData() =
        runBlocking {
            services.database.clearAllTables()
            services.repository.addCheckin(LocalDate.now(), LocalTime.of(8, 0), 4)
            services.settingsStore.setOnboardingDone(true)
        }

    private fun givenFirstRun() =
        runBlocking {
            services.database.clearAllTables()
            services.settingsStore.setOnboardingDone(false)
        }

    /** The scenario starts its own task; the link's NEW_TASK/SINGLE_TOP flags would only confuse its bookkeeping. */
    private fun launch(intent: Intent = Intent(context, MainActivity::class.java)) {
        scenario = ActivityScenario.launch(intent.setFlags(0))
    }

    private fun onboardingDone() =
        runBlocking {
            services.settingsStore
                .settings()
                .first()
                .onboardingDone
        }

    private fun editorOpen() = rule.onAllNodesWithTag("entryText").fetchSemanticsNodes().isNotEmpty()

    private fun awaitEditor() = rule.waitUntil(TIMEOUT_MILLIS) { editorOpen() }

    private fun awaitText(text: String) =
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @After
    fun cleanUp() {
        scenario?.close()
        runBlocking {
            services.database.clearAllTables()
            services.settingsStore.setOnboardingDone(true)
        }
    }

    @Test
    fun theLinkOpensTheEditorAtColdStart() {
        givenData()
        launch(DeepLinks.newEntryIntent(context))
        awaitEditor()
    }

    @Test
    fun aLinkWithTextOpensTheEditorWithThatTextAndOnlyOnce() {
        givenData()
        launch(DeepLinks.newEntryIntent(context, "carried over words"))
        awaitEditor()
        rule.onNodeWithTag("entryText").assertTextContains("carried over words")
        // Discarding leaves the text behind: a recreation does not bring it back.
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Discard").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { !editorOpen() }
        checkNotNull(scenario).recreate()
        rule.waitForIdle()
        assertFalse(editorOpen())
    }

    @Test
    fun theLinkOpensTheEditorWhileTheAppIsRunning() {
        givenData()
        launch()
        awaitText("Today")
        assertFalse(editorOpen())
        InstrumentationRegistry.getInstrumentation().targetContext.startActivity(DeepLinks.newEntryIntent(context))
        awaitEditor()
    }

    @Test
    fun aRestoredActivityDoesNotRepeatTheLinkItWasStartedWith() {
        givenData()
        launch(DeepLinks.newEntryIntent(context))
        awaitEditor()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntil(TIMEOUT_MILLIS) { !editorOpen() }
        // After process death the restored activity is handed its original, unmarked launch intent.
        checkNotNull(scenario).onActivity { it.intent = DeepLinks.newEntryIntent(context) }
        checkNotNull(scenario).recreate()
        // Between the old window and the new one there is no compose hierarchy, which the rule reports as an error.
        val until = System.currentTimeMillis() + TIMEOUT_MILLIS

        fun homeShown() =
            runCatching { rule.onAllNodesWithText("Today").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        while (!homeShown()) {
            check(System.currentTimeMillis() < until) { "Home never showed after recreate" }
            Thread.sleep(POLL_MILLIS)
        }
        rule.waitForIdle()
        assertFalse(editorOpen())
    }

    @Test
    fun aLinkOnFirstRunSkipsOnboardingAndOpensTheEditor() {
        givenFirstRun()
        launch(DeepLinks.newEntryIntent(context))
        awaitEditor()
        assertTrue(rule.onAllNodesWithText("Start fresh").fetchSemanticsNodes().isEmpty())
        assertFalse("onboarding is still to come", onboardingDone())
    }

    @Test
    fun anEmptyFirstRunShowsOnboardingAndStartFreshLandsOnHome() {
        givenFirstRun()
        launch()
        awaitText("Start fresh")
        rule.onNodeWithText("Import a backup").assertExists()
        rule.onNodeWithText("Start fresh").performClick()
        awaitText("Today")
        assertTrue(rule.onAllNodesWithText("Start fresh").fetchSemanticsNodes().isEmpty())
        rule.waitUntil(TIMEOUT_MILLIS) { onboardingDone() }
    }

    @Test
    fun existingDataNeverShowsOnboarding() {
        givenData()
        runBlocking { services.settingsStore.setOnboardingDone(false) }
        launch()
        awaitText("Today")
        assertTrue(rule.onAllNodesWithText("Start fresh").fetchSemanticsNodes().isEmpty())
        rule.waitUntil(TIMEOUT_MILLIS) { onboardingDone() }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 100L
    }
}
