package com.dayline.app.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.dayline.app.R
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.foldSidePadding
import com.dayline.app.ui.common.rememberWindowSpan
import com.dayline.app.ui.navigation.LocalAppLayout
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The editor in Material 3's [ModalBottomSheet]: its scrim, slide, handle, drag and Back, as designed. It has one
 * height: it slides straight up to full height. Nothing takes the focus when it opens (no keyboard until the user
 * taps the text field). The sheet never hides by itself: every way of hiding it (a drag down, the handle, the
 * scrim, Back) is vetoed and asked of [content] instead (see [EditorSession.closeRequests]), which closes at once
 * or asks about unsaved text first. [onSessionEnd] says that an opening is over.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorDrawer(
    state: EditorDrawerState,
    modifier: Modifier = Modifier,
    onSessionEnd: (session: Long) -> Unit = {},
    content: @Composable (EditorSession) -> Unit,
) {
    val open = state.open ?: return
    val currentOnSessionEnd by rememberUpdatedState(onSessionEnd)
    // Per opening: nothing remembered by one (a discard question, a scroll, a veto) reaches the next.
    key(open.session) {
        // Gone from the composition once the sheet has left: the session has ended, unless this is only a recreation
        // of the screen with the sheet still open.
        DisposableEffect(open.session) {
            onDispose { if (state.open?.session != open.session) currentOnSessionEnd(open.session) }
        }
        Sheet(open, state, modifier, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(
    open: OpenEditor,
    state: EditorDrawerState,
    modifier: Modifier = Modifier,
    content: @Composable (EditorSession) -> Unit,
) {
    val paneTitleText = stringResource(R.string.editor_drawer_title)
    val scope = rememberCoroutineScope()
    // Buffered, so a request made before the editor starts collecting is not lost.
    val requests = remember { Channel<Unit>(Channel.CONFLATED) }
    val closeRequests = remember(requests) { requests.receiveAsFlow() }
    var allowHide by remember { mutableStateOf(false) }
    val currentAllowHide by rememberUpdatedState { allowHide }
    val sheetState =
        rememberModalBottomSheetState(
            // One height: it slides straight up to full height, and one drag down asks to hide it.
            skipPartiallyExpanded = true,
            confirmValueChange =
                remember(requests) {
                    { target ->
                        // Only a close the editor has agreed to may hide the sheet; any other try (a drag down, the
                        // scrim, Back, the accessibility action) asks the editor instead.
                        (target != SheetValue.Hidden || currentAllowHide()).also { if (!it) requests.trySend(Unit) }
                    }
                },
        )
    // The keyboard goes first, and the sheet leaves once it is gone: it then slides out whole, with no keyboard
    // going away under it (a leftover strip, a jump).
    // The sheet is a window of its own: its focus, keyboard and insets are read inside it (see KeyboardGate).
    val gate = remember { KeyboardGate() }
    val close =
        remember<() -> Unit>(state, sheetState, gate) {
            {
                allowHide = true
                scope.launch {
                    gate.dismiss()
                    sheetState.hide()
                    state.close()
                }
            }
        }
    val session =
        EditorSession(
            id = open.session,
            target = open.target,
            closeRequests = closeRequests,
            onClose = close,
            initialText = open.initialText,
        )
    val short = LocalAppLayout.current.shortEditor
    val bottomAndSides = WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
    ModalBottomSheet(
        onDismissRequest = { state.close() },
        modifier = modifier,
        sheetState = sheetState,
        // A phone on its side uses its whole width (the short editor needs it); the sheet's usual cap is for tablets.
        // Over a hinge (a book posture) it is as wide as the window and its content takes one side of the fold.
        sheetMaxWidth =
            if (short || LocalAppLayout.current.bookFold != null) Dp.Infinity else BottomSheetDefaults.SheetMaxWidth,
        // No handle on a phone on its side: its 48 dp are too much of the little height there is (the scrim, Back and
        // the editor's own Back button still close it).
        dragHandle = if (short) null else ({ BottomSheetDefaults.DragHandle() }),
        contentWindowInsets = { WindowInsets(0) },
    ) {
        // In a tabletop posture the content stays above the fold (the sheet is a window of its own, and so is
        // measured here); what the system bars or the keyboard already take of that is not taken twice.
        val span = rememberWindowSpan()
        val density = LocalDensity.current
        val belowFold = span.belowFold(LocalAppLayout.current.tabletopFold?.top)
        val clearance =
            with(density) { (belowFold - WindowInsets.safeDrawing.getBottom(density)).coerceAtLeast(0).toDp() }
        // Above the keyboard and the system bars, with the sheet itself running to the screen's edge.
        Box(
            Modifier
                .testTag("drawerSheet")
                .fillMaxHeight()
                .then(span.modifier)
                .padding(foldSidePadding(span))
                .padding(bottom = clearance)
                .windowInsetsPadding(
                    // Without the handle, the content itself clears the status bar.
                    WindowInsets.safeDrawing.only(
                        if (short) WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal else bottomAndSides,
                    ),
                )
                // A pane of its own for a screen reader: announced when it appears, and read as one group.
                .semantics {
                    paneTitle = paneTitleText
                    isTraversalGroup = true
                    // The handle gave a screen reader its dismiss action; without it the pane has its own, which asks
                    // the editor like every other close (so unsaved text is still asked about).
                    if (short) {
                        dismiss {
                            requests.trySend(Unit)
                            true
                        }
                    }
                },
        ) {
            ProvideKeyboardDismissal(gate)
            content(session)
        }
    }
}

/** How the sheet gets the keyboard out of the way; set from inside the sheet's window, used by whoever closes it. */
private class KeyboardGate {
    var dismiss: suspend () -> Unit = {}
}

/**
 * Teaches [gate] to clear focus and hide the keyboard, and to wait until the keyboard has gone, as seen from inside
 * the sheet's window (the one the text field and the keyboard belong to).
 */
@Composable
private fun ProvideKeyboardDismissal(gate: KeyboardGate) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    SideEffect {
        gate.dismiss = {
            focus.clearFocus()
            keyboard?.hide()
            withTimeoutOrNull(Motion.KEYBOARD_WAIT_MILLIS) { snapshotFlow { ime.getBottom(density) }.first { it == 0 } }
        }
    }
}
