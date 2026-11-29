package com.dayline.app.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import com.dayline.app.R
import com.dayline.app.ui.common.Motion
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the sheet adds around the editor. */
class DrawerChrome(
    /** True once the sheet has finished opening to full height (and is not on its way anywhere else). */
    val settled: Boolean,
    /** Whether the editor has taken the focus for this opening already (kept across a rotation). */
    val focusAsked: Boolean,
    val onFocusAsked: () -> Unit,
)

/**
 * One opening of the editor in the sheet. [closeRequests] carries every way of asking to close (back, the scrim, a
 * drag down); the editor answers each like its own back button: close, or ask first when there is unsaved text.
 * [onSaved] is told which entry a save wrote, before [onClose] hides the sheet.
 */
@Suppress("LongParameterList") // One opening's facts and callbacks, handed to the editor as one thing.
class EditorSession(
    val id: Long,
    val target: EditorTarget,
    val closeRequests: Flow<Unit>,
    val chrome: DrawerChrome,
    val onSaved: suspend (SavedEntry) -> Unit,
    /** Called when the user starts a save, before anything is written. */
    val onSaving: () -> Unit,
    val onClose: () -> Unit,
)

/**
 * The editor in Material 3's [ModalBottomSheet]: its scrim, slide, handle, drag and Back, as designed. It opens to
 * half height and goes to full height once it has settled (the keyboard comes with it). The sheet never hides by
 * itself: every way of hiding it (a drag down, the scrim, Back) is vetoed and asked of [content] instead (see
 * [EditorSession.closeRequests]), which closes at once or asks about unsaved text first. [onSaveStart] and
 * [onFinishSave] bracket a save; [onSessionEnd] says that an opening is over.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorDrawer(
    state: EditorDrawerState,
    modifier: Modifier = Modifier,
    onFinishSave: suspend (SavedEntry) -> Unit = {},
    onSaveStart: () -> Unit = {},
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
        Sheet(open, state, onFinishSave, onSaveStart, modifier, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(
    open: OpenEditor,
    state: EditorDrawerState,
    onFinishSave: suspend (SavedEntry) -> Unit,
    onSaveStart: () -> Unit,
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
            skipPartiallyExpanded = false,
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
    val finishSave: suspend (SavedEntry) -> Unit =
        remember(onFinishSave, gate) {
            { entry ->
                gate.dismiss()
                onFinishSave(entry)
            }
        }
    // Half height first (the sheet's own opening); then full height, once per opening, where the editor can take
    // the keyboard.
    var openedFull by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sheetState.currentValue) {
        if (!openedFull && sheetState.currentValue == SheetValue.PartiallyExpanded) {
            openedFull = true
            sheetState.expand()
        }
    }
    val settled = sheetState.currentValue == SheetValue.Expanded && sheetState.targetValue == SheetValue.Expanded
    val session =
        EditorSession(
            id = open.session,
            target = open.target,
            closeRequests = closeRequests,
            chrome = DrawerChrome(settled, state.focusAsked, state::markFocusAsked),
            onSaved = finishSave,
            onSaving = onSaveStart,
            onClose = close,
        )
    ModalBottomSheet(
        onDismissRequest = { state.close() },
        modifier = modifier,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        contentWindowInsets = { WindowInsets(0) },
    ) {
        // Above the keyboard and the system bars, with the sheet itself running to the screen's edge.
        Box(
            Modifier
                .testTag("drawerSheet")
                .fillMaxHeight()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                )
                // A pane of its own for a screen reader: announced when it appears, and read as one group.
                .semantics {
                    paneTitle = paneTitleText
                    isTraversalGroup = true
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
