package com.dayline.app.ui.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.TimelineBuilder
import com.dayline.app.ui.day.timelineItems
import com.dayline.app.ui.editor.DraftStore
import com.dayline.app.ui.editor.EditorContent
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.editor.EditorViewModel
import com.dayline.app.ui.editor.editorActions
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Saving is simple: the drawer closes and the entry shows in the timeline through the list's own item animation.
 * Nothing flies from the drawer (no node tagged `morphCard` ever exists). The real editor, a real database and the
 * real navigation graph, as the app has them.
 */
class SimpleSaveNavTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore
    private lateinit var folder: File
    private val sessions = EditorSessions()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = JournalRepository(db)
        folder = File(context.cacheDir, "simple-save-drafts-${System.nanoTime()}")
        drafts = DraftStore(folder)
        runBlocking { repo.addEntry(today, LocalTime.of(8, 0), OLD_TEXT) }
    }

    @After
    fun tearDown() {
        sessions.releaseAll()
        db.close()
        folder.deleteRecursively()
    }

    private fun start(animations: Boolean = true) {
        // As the app's activity is: edge to edge, so the keyboard does not resize the window under the drawer.
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides { animations }) {
                    NavGraph(
                        clock = clock,
                        sessions = sessions,
                        home = { _, onOpenEntry, _ ->
                            val entries by remember { repo.entriesFor(today) }.collectAsState(emptyList())
                            val timeFormat = rememberTimeFormatter()
                            LazyColumn(Modifier.fillMaxSize()) {
                                timelineItems(
                                    TimelineBuilder.build(entries, emptyList()),
                                    timeFormat,
                                    TimelineActions(onOpenEntry),
                                    moodColors = false,
                                )
                            }
                        },
                        editor = { session ->
                            val vm =
                                remember(session.id) {
                                    sessions.obtain(session.id) { handle ->
                                        EditorViewModel(
                                            repo,
                                            clock,
                                            handle,
                                            drafts,
                                            (session.target as? EditorTarget.Entry)?.id,
                                            today,
                                        )
                                    }
                                }
                            EditorContent(
                                ui = vm.ui,
                                actions = editorActions(vm, session),
                                clock = clock,
                                closeRequests = session.closeRequests,
                                chrome = session.chrome,
                            )
                        },
                    )
                }
            }
        }
    }

    private fun flying() = rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isNotEmpty()

    /** Types [text], saves, and steps the clock frame by frame; returns whether anything ever flew. */
    private fun typeAndSave(text: String): Boolean {
        rule.waitForIdle()
        rule.onNodeWithTag("entryText").performTextReplacement(text)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Save").performClick()
        var flew = false
        // The save's database write and the keyboard's exit run on real time, not on the test clock, so the wait is
        // bounded in real time: a slow emulator must not run out of frames before they finish.
        val deadline = System.currentTimeMillis() + MAX_REAL_WAIT_MILLIS
        while (rule.onAllNodesWithTag("entryText").fetchSemanticsNodes().isNotEmpty()) {
            check(System.currentTimeMillis() < deadline) {
                "the drawer never closed\n" +
                    rule.onNodeWithTag("drawerSheet", useUnmergedTree = true).printToString()
            }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(REAL_PAUSE_MILLIS)
            flew = flew || flying()
        }
        repeat(TAIL_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(REAL_PAUSE_MILLIS)
            flew = flew || flying()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return flew
    }

    @Test
    fun editingAnEntryDoesNotFlyAndTheCardShowsTheNewTextOnly() {
        start()
        rule.onNodeWithText(OLD_TEXT).performClick()
        val flew = typeAndSave("Edited text")
        assertFalse("something flew from the drawer", flew)
        rule.onAllNodesWithTag("entryText").assertNone()
        rule.onNodeWithText("Edited text").assertExists()
        rule.onAllNodesWithText(OLD_TEXT).assertNone()
    }

    @Test
    fun aNewEntryDoesNotFlyAndItsCardAppearsBesideTheOldOne() {
        start()
        rule.onNodeWithContentDescription("New entry").performClick()
        val flew = typeAndSave("A brand new entry")
        assertFalse("something flew from the drawer", flew)
        rule.onNodeWithText("A brand new entry").assertExists()
        rule.onNodeWithText(OLD_TEXT).assertExists()
    }

    @Test
    fun withAnimationsOffANewEntryEndsTheSame() {
        start(animations = false)
        rule.onNodeWithContentDescription("New entry").performClick()
        val flew = typeAndSave("A brand new entry")
        assertFalse("something flew from the drawer", flew)
        rule.onNodeWithText("A brand new entry").assertExists()
        rule.onNodeWithText(OLD_TEXT).assertExists()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertNone() {
        check(fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()) { "expected no such node" }
    }

    private companion object {
        const val OLD_TEXT = "The old entry"
        const val MAX_REAL_WAIT_MILLIS = 20_000L
        const val TAIL_FRAMES = 60
        const val REAL_PAUSE_MILLIS = 5L
    }
}
