package com.dayline.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.Flow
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
 * its own editor state and a saved or discarded draft is never shown again. A new entry may open with an
 * [initialText] (carried over from the quick drawer); it is not saved with the screen, because the editor's own draft
 * keeps the text.
 */
data class OpenEditor(
    val target: EditorTarget,
    val session: Long,
    val initialText: String = "",
)

/**
 * One opening of the editor in the sheet. [closeRequests] carries every way of asking to close (back, the scrim, a
 * drag down); the editor answers each like its own back button: close, or ask first when there is unsaved text.
 * [onClose] hides the keyboard and then the sheet.
 */
class EditorSession(
    val id: Long,
    val target: EditorTarget,
    val closeRequests: Flow<Unit>,
    val onClose: () -> Unit,
    val initialText: String = "",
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

    fun openNew(
        date: LocalDate,
        text: String = "",
    ) = open(EditorTarget.New(date), text)

    fun openEntry(id: Long) = open(EditorTarget.Entry(id))

    fun close() {
        open = null
    }

    private fun open(
        target: EditorTarget,
        text: String = "",
    ) {
        open = OpenEditor(target, nextSession++, text)
    }

    companion object {
        // Read by index: an older version saved a fourth entry (the focus flag), which is ignored.
        val Saver: Saver<EditorDrawerState, Any> =
            listSaver<EditorDrawerState, String>(
                save = {
                    val open = it.open
                    listOf(
                        open?.target?.encode().orEmpty(),
                        open?.session.toString(),
                        it.nextSession.toString(),
                    )
                },
                restore = { saved ->
                    val target = EditorTarget.decode(saved[0])
                    val session = saved[1].toLongOrNull()
                    val next = saved[2].toLongOrNull() ?: 1L
                    EditorDrawerState(
                        initial = if (target != null && session != null) OpenEditor(target, session) else null,
                        nextSession = next,
                    )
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
