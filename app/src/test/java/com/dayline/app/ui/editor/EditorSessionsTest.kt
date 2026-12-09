package com.dayline.app.ui.editor

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** The per-opening view models of the editor drawer, with the real [EditorViewModel] and a real database. */
@RunWith(RobolectricTestRunner::class)
class EditorSessionsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val main = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var drafts: DraftStore
    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(today.atTime(20, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        drafts = DraftStore(File(folder.root, "drafts"))
    }

    @After
    fun tearDown() {
        main.stopViewModels()
        db.close()
    }

    private fun EditorSessions.open(session: Long): EditorViewModel =
        obtain(session) { handle: SavedStateHandle ->
            main.track(EditorViewModel(repo, clock, handle, drafts, null, today))
        }

    private fun roundTrip(bundle: Bundle): Bundle {
        val parcel = Parcel.obtain()
        parcel.writeBundle(bundle)
        parcel.setDataPosition(0)
        val copy = parcel.readBundle(javaClass.classLoader)!!
        parcel.recycle()
        return copy
    }

    @Test
    fun openingAndClosingManyTimesLeavesOnlyTheOpenSessionAlive() {
        val sessions = EditorSessions()
        val closed = mutableListOf<EditorViewModel>()
        for (session in 1L..OPENINGS) {
            val vm = sessions.open(session)
            assertEquals(setOf(session), sessions.liveSessions)
            assertFalse(vm.released)
            sessions.release(session)
            assertTrue("session $session was not released", vm.released)
            closed += vm
        }
        assertTrue(sessions.liveSessions.isEmpty())
        assertTrue(closed.all { it.released })
    }

    @Test
    fun aRotationAsksForTheSameSessionAndGetsTheSameViewModelWithItsText() {
        val sessions = EditorSessions()
        val before = sessions.open(1)
        before.onTextChange("kept through the rotation")
        val after = sessions.open(1)
        assertSame(before, after)
        assertEquals("kept through the rotation", after.ui.text)
        assertFalse(after.released)
    }

    @Test
    fun anOpenSessionsUnsavedTextSurvivesProcessDeath() {
        val sessions = EditorSessions()
        sessions.open(1).onTextChange("typed before the process died")
        val saved = roundTrip(sessions.saveState())

        val reborn = EditorSessions()
        reborn.restore(saved)
        val vm = reborn.open(1)
        assertEquals("typed before the process died", vm.ui.text)
        assertEquals(setOf(1L), reborn.liveSessions)
    }

    @Test
    fun aRestoredSessionNobodyHasAskedForYetIsSavedAgain() {
        // The app was restored behind the lock gate and saved again before the unlock opened the editor.
        val sessions = EditorSessions()
        sessions.open(1).onTextChange("typed before the first death")
        val firstDeath = roundTrip(sessions.saveState())

        val whileLocked = EditorSessions()
        whileLocked.restore(firstDeath)
        val secondDeath = roundTrip(whileLocked.saveState())

        val afterUnlock = EditorSessions()
        afterUnlock.restore(secondDeath)
        assertEquals("typed before the first death", afterUnlock.open(1).ui.text)
    }

    @Test
    fun aReleasedSessionIsNotSavedAndNotRestored() {
        val sessions = EditorSessions()
        sessions.open(1).onTextChange("first")
        sessions.open(2).onTextChange("second")
        sessions.release(1)
        val saved = sessions.saveState()
        assertFalse(saved.containsKey("1"))
        assertTrue(saved.containsKey("2"))
    }

    @Test
    fun clearingTheHolderReleasesEverySession() {
        val sessions = EditorSessions()
        val first = sessions.open(1)
        val second = sessions.open(2)
        sessions.releaseAll()
        assertTrue(first.released && second.released)
        assertTrue(sessions.liveSessions.isEmpty())
    }

    private companion object {
        const val OPENINGS = 5L
    }
}
