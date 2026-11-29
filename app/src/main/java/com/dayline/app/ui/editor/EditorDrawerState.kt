package com.dayline.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.time.LocalDate

/** What the editor drawer is open for. */
sealed interface EditorTarget {
    /** A new entry on [date]. */
    data class New(
        val date: LocalDate,
    ) : EditorTarget

    /** The existing entry [id]. */
    data class Entry(
        val id: Long,
    ) : EditorTarget

    fun encode(): String =
        when (this) {
            is New -> "$NEW_PREFIX$date"
            is Entry -> "$ENTRY_PREFIX$id"
        }

    companion object {
        private const val NEW_PREFIX = "new:"
        private const val ENTRY_PREFIX = "entry:"

        /** The target [encode] wrote, or null if [text] is not one. */
        fun decode(text: String): EditorTarget? =
            when {
                text.startsWith(NEW_PREFIX) ->
                    runCatching { LocalDate.parse(text.removePrefix(NEW_PREFIX)) }.getOrNull()?.let(::New)
                text.startsWith(ENTRY_PREFIX) -> text.removePrefix(ENTRY_PREFIX).toLongOrNull()?.let(::Entry)
                else -> null
            }
    }
}

/**
 * The drawer that is open: its [target], and a [session] number that is new at every opening, so each opening gets
 * its own editor state and a saved or discarded draft is never shown again.
 */
data class OpenEditor(
    val target: EditorTarget,
    val session: Long,
)

/**
 * The one place that holds whether the editor drawer is closed, or open for a new entry or an existing one. It is
 * saved with the screen (rotation, process death); the text itself survives through the editor's own draft.
 */
@Stable
class EditorDrawerState(
    initial: OpenEditor? = null,
    private var nextSession: Long = (initial?.session ?: 0L) + 1,
) {
    /** The open drawer, or null when it is closed. */
    var open: OpenEditor? by mutableStateOf(initial)
        private set

    /** Whether the editor has taken the focus for this opening already (it does so once; a rotation keeps this). */
    var focusAsked: Boolean by mutableStateOf(false)
        private set

    fun markFocusAsked() {
        focusAsked = true
    }

    fun openNew(date: LocalDate) = open(EditorTarget.New(date))

    fun openEntry(id: Long) = open(EditorTarget.Entry(id))

    fun close() {
        open = null
    }

    private fun open(target: EditorTarget) {
        focusAsked = false
        open = OpenEditor(target, nextSession++)
    }

    companion object {
        private const val FOCUS_ASKED_INDEX = 3

        val Saver: Saver<EditorDrawerState, Any> =
            listSaver<EditorDrawerState, String>(
                save = {
                    val open = it.open
                    listOf(
                        open?.target?.encode().orEmpty(),
                        open?.session.toString(),
                        it.nextSession.toString(),
                        it.focusAsked.toString(),
                    )
                },
                restore = { saved ->
                    val target = EditorTarget.decode(saved[0])
                    val session = saved[1].toLongOrNull()
                    val next = saved[2].toLongOrNull() ?: 1L
                    EditorDrawerState(
                        initial = if (target != null && session != null) OpenEditor(target, session) else null,
                        nextSession = next,
                    ).also { state -> if (saved.getOrNull(FOCUS_ASKED_INDEX) == "true") state.markFocusAsked() }
                },
            )
    }
}

/** A drawer state saved with the screen, open for [initial] the first time. */
@Composable
fun rememberEditorDrawerState(initial: EditorTarget? = null): EditorDrawerState =
    rememberSaveable(saver = EditorDrawerState.Saver) {
        EditorDrawerState(initial = initial?.let { OpenEditor(it, 1L) })
    }
