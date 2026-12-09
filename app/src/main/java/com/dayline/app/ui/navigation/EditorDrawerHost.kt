package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.ui.editor.EditorDrawer
import com.dayline.app.ui.editor.EditorDrawerState
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorSessions

/**
 * Everything that makes the editor a drawer over the screens: the editor sessions (one view model per opening, kept
 * across rotation; the activity saves them across process death, see [EditorSessions.keepInSavedState], so that
 * the save works while the lock gate has taken this host out of the composition), and the drawer itself. [screens]
 * is the app under the drawer. The drawer is Material 3's sheet, a window of its own: while it is open it takes
 * Back, touch and TalkBack, so the screens need no hiding of their own.
 *
 * Save is simple: the entry is written, the keyboard hides, the drawer slides down, and the entry shows in the
 * timeline through the list's own item animation. Nothing flies from the drawer.
 */
@Composable
internal fun EditorDrawerHost(
    drawer: EditorDrawerState,
    editor: @Composable (session: EditorSession) -> Unit,
    sessions: EditorSessions = viewModel(),
    screens: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // The sheet is a window of its own, so under it nothing is reachable by touch, by Back or by TalkBack.
        screens()
        EditorDrawer(
            state = drawer,
            onSessionEnd = { sessions.release(it) },
            content = editor,
        )
    }
}
