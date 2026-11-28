package com.dayline.app.ui.editor

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The drawer around the real [EditorViewModel], a real database and a real draft store. [sessions] stands for the
 * activity's retained holder: the rotation (a restore of the composition's saved state) keeps it, as the real one.
 */
class EditorDrawerRealViewModelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore
    private lateinit var folder: File
    private lateinit var state: EditorDrawerState
    private val sessions = EditorSessions()
    private val opened = mutableListOf<EditorViewModel>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = JournalRepository(db)
        folder = File(context.cacheDir, "drawer-drafts-${System.nanoTime()}")
        drafts = DraftStore(folder)
    }

    @After
    fun tearDown() {
        sessions.releaseAll()
        db.close()
        folder.deleteRecursively()
    }

    private fun content(tester: StateRestorationTester) {
        tester.setContent {
            state = rememberEditorDrawerState()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                EditorDrawer(state, onSessionEnd = { sessions.release(it) }) { session ->
                    val vm =
                        remember(session.id) {
                            sessions
                                .obtain(session.id) { handle ->
                                    EditorViewModel(repo, clock, handle, drafts, null, today)
                                }.also { if (it !in opened) opened += it }
                        }
                    EditorContent(
                        ui = vm.ui,
                        actions = editorActions(vm, session),
                        clock = clock,
                        closeRequests = session.closeRequests,
                        chrome = session.chrome,
                    )
                }
            }
        }
    }

    private fun open() {
        rule.runOnUiThread { state.openNew(today) }
        rule.waitForIdle()
    }

    @Test
    fun unsavedTextSurvivesARotationWithTheRealViewModelAndTheSameInstance() {
        val tester = StateRestorationTester(rule)
        content(tester)
        open()
        rule.onNodeWithTag("entryText").performTextInput("kept through the rotation")
        val before = opened.single()

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithTag("entryText").assertTextContains("kept through the rotation")
        assertEquals(1, opened.size)
        assertEquals(setOf(state.open!!.session), sessions.liveSessions)
        assertFalse(before.released)
    }

    @Test
    fun openingAndClosingTheDrawerManyTimesReleasesEverySessionButTheOpenOne() {
        val tester = StateRestorationTester(rule)
        content(tester)
        repeat(OPENINGS) {
            open()
            assertEquals("live sessions", 1, sessions.liveSessions.size)
            rule.runOnUiThread { state.close() }
            rule.waitForIdle()
        }
        assertTrue(sessions.liveSessions.isEmpty())
        assertEquals(OPENINGS, opened.size)
        assertTrue(opened.all { it.released })
        // And one more opening works as the first did.
        open()
        assertEquals(1, sessions.liveSessions.size)
        assertFalse(opened.last().released)
    }

    private companion object {
        const val OPENINGS = 3
    }
}
