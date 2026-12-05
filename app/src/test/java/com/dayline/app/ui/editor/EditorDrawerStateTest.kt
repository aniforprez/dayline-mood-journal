package com.dayline.app.ui.editor

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class EditorDrawerStateTest {
    private val date = LocalDate.of(2026, 11, 20)

    private fun roundTrip(state: EditorDrawerState): EditorDrawerState {
        val saved = with(EditorDrawerState.Saver) { SaverScope { true }.save(state) }
        return EditorDrawerState.Saver.restore(checkNotNull(saved))!!
    }

    @Test
    fun startsClosed() {
        assertNull(EditorDrawerState().open)
    }

    @Test
    fun opensForANewEntryOnADateAndForAnExistingEntry() {
        val state = EditorDrawerState()
        state.openNew(date)
        assertEquals(EditorTarget.New(date), state.open?.target)
        state.openEntry(42)
        assertEquals(EditorTarget.Entry(42), state.open?.target)
        state.close()
        assertNull(state.open)
    }

    @Test
    fun aNewEntryCanOpenWithAnInitialTextThatIsNotSavedWithTheState() {
        val state = EditorDrawerState()
        state.openNew(date, "carried over")
        assertEquals("carried over", state.open?.initialText)
        // The editor's own draft keeps the text across process death; the drawer state does not hold it.
        assertEquals("", roundTrip(state).open?.initialText)
        state.openEntry(1)
        assertEquals("", state.open?.initialText)
    }

    @Test
    fun everyOpeningGetsItsOwnSessionSoANewDraftNeverReusesASavedOne() {
        val state = EditorDrawerState()
        state.openNew(date)
        val first = state.open!!.session
        state.close()
        state.openNew(date)
        assertNotEquals(first, state.open!!.session)
    }

    @Test
    fun anOpenDrawerSurvivesSavingAndRestoring() {
        val state = EditorDrawerState()
        state.openEntry(7)
        val restored = roundTrip(state)
        assertEquals(state.open, restored.open)
    }

    @Test
    fun aStateSavedByAnOlderVersionWithAnExtraEntryStillRestores() {
        // Older versions saved a fourth entry (whether the editor had asked for the focus).
        val restored = EditorDrawerState.Saver.restore(listOf("entry:7", "3", "4", "true"))!!
        assertEquals(EditorTarget.Entry(7), restored.open?.target)
        assertEquals(3L, restored.open?.session)
        restored.close()
        restored.openNew(date)
        assertEquals(4L, restored.open?.session)
    }

    @Test
    fun aClosedDrawerStaysClosedAndKeepsCountingSessions() {
        val state = EditorDrawerState()
        state.openNew(date)
        val used = state.open!!.session
        state.close()
        val restored = roundTrip(state)
        assertNull(restored.open)
        restored.openNew(date)
        assertNotEquals(used, restored.open!!.session)
    }

    @Test
    fun aNewEntryTargetSurvivesTheRoundTripWithItsDate() {
        val state = EditorDrawerState()
        state.openNew(date)
        assertEquals(EditorTarget.New(date), roundTrip(state).open?.target)
    }

    @Test
    fun anUnreadableTargetDecodesToNothing() {
        assertNull(EditorTarget.decode("nonsense"))
        assertNull(EditorTarget.decode("new:not-a-date"))
        assertNull(EditorTarget.decode("entry:x"))
    }
}
