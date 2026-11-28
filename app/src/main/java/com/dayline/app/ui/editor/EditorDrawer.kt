package com.dayline.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.common.LocalAnimatedVisibilityScope
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.theme.Spacing
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.math.roundToInt

private val SheetCorner = 28.dp
private val SheetTopGap = 24.dp
private val DragThreshold = 80.dp
private val HandleWidth = 32.dp
private val HandleHeight = 4.dp
private const val SCRIM_ALPHA = 0.32f
private const val HANDLE_ALPHA = 0.4f

/** What the drawer adds around the editor: whether it is at full height, and the drag area on its header. */
class DrawerChrome(
    val expanded: Boolean,
    /** True once the drawer has finished opening (and is not on its way out). */
    val settled: Boolean,
    val dragModifier: Modifier,
    val onToggleExpanded: () -> Unit,
)

/**
 * One opening of the editor in the drawer. [closeRequests] carries every way of asking to close (back, the scrim,
 * a drag down); the editor answers each like its own back button: close, or ask first when there is unsaved text.
 * [onSaved] is told which entry a save wrote, before [onClose] closes the drawer.
 * (The drawer's parameter of the same job is `onFinishSave`.)
 */
class EditorSession(
    val id: Long,
    val target: EditorTarget,
    val closeRequests: Flow<Unit>,
    val chrome: DrawerChrome,
    val onSaved: suspend (SavedEntry) -> Unit,
    val onClose: () -> Unit,
)

private class LastOpen {
    var value: OpenEditor? = null
}

/**
 * The editor as a drawer over whatever screen opened it: a scrim and a panel drawn in the layout itself (not a
 * dialog window), so a shared element can cross between the panel and the screen under it. It opens to fit its
 * content, above the keyboard, and can be dragged up to full height. Dragging down, tapping the scrim and Back
 * ask [content] to close (see [EditorSession.closeRequests]). While it is open, whoever composes this hides the
 * screen under it from accessibility.
 */
@Composable
fun EditorDrawer(
    state: EditorDrawerState,
    modifier: Modifier = Modifier,
    onFinishSave: suspend (SavedEntry) -> Unit = {},
    onSessionEnd: (session: Long) -> Unit = {},
    content: @Composable (EditorSession) -> Unit,
) {
    val open = state.open
    val currentOnSessionEnd by rememberUpdatedState(onSessionEnd)
    // The panel stays composed while it slides away, so it shows what it showed.
    val last = remember { LastOpen() }
    if (open != null) last.value = open
    val shown = open ?: last.value
    // Per opening, and buffered: a request made before the editor starts collecting is not lost, and one that was
    // never taken does not leak into the next opening.
    val requests = remember(shown?.session) { Channel<Unit>(Channel.CONFLATED) }
    val closeRequests = remember(requests) { requests.receiveAsFlow() }
    val requestClose = remember<() -> Unit>(requests) { { requests.trySend(Unit) } }
    val visible = open != null
    val close = remember(state) { { state.close() } }
    // The text field leaves with the drawer; the keyboard must not stay over the screen below.
    val focus = LocalFocusManager.current
    LaunchedEffect(visible) { if (!visible) focus.clearFocus() }
    // While the drawer is open Back closes it (asking first if there is unsaved text). The screens under it get a
    // switched-off navigation event dispatcher meanwhile (see NavGraph), so Back never pops them.
    BackHandler(enabled = visible) { requestClose() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(Motion.spec(Motion.DRAWER_MILLIS)),
            exit = fadeOut(Motion.spec(Motion.DRAWER_MILLIS)),
        ) {
            // A tap that arrives while the drawer is still opening (a double tap on the entry that opened it) is
            // swallowed, not taken for a tap outside. While it leaves, the scrim lets taps through to the screen.
            val interactive = transition.targetState == EnterExitState.Visible
            val settled = transition.currentState == EnterExitState.Visible
            Scrim(interactive) { if (settled) requestClose() }
        }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(Motion.spec(Motion.DRAWER_MILLIS)) { it },
            exit = slideOutVertically(Motion.spec(Motion.DRAWER_MILLIS)) { it },
        ) {
            if (shown != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                    // Gone from the composition once the exit is over: the session has ended, unless this is only a
                    // recreation of the screen with the drawer still open.
                    DisposableEffect(shown.session) {
                        onDispose { if (state.open?.session != shown.session) currentOnSessionEnd(shown.session) }
                    }
                    val settled =
                        transition.currentState == EnterExitState.Visible &&
                            transition.targetState == EnterExitState.Visible
                    Sheet(
                        shown = shown,
                        maxHeight = maxHeight - topInset - SheetTopGap,
                        requests = closeRequests,
                        requestClose = requestClose,
                        settled = settled,
                        onFinishSave = onFinishSave,
                        onClose = close,
                        content = content,
                    )
                }
            }
        }
    }
}

/** The dim layer. Only while [interactive] does it take taps (and offer "close" to a screen reader). */
@Composable
private fun Scrim(
    interactive: Boolean,
    onTap: () -> Unit,
) {
    val label = stringResource(R.string.editor_drawer_close)
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .testTag("drawerScrim")
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
            .then(
                if (interactive) {
                    Modifier
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = label,
                            role = Role.Button,
                            onClick = onTap,
                        ).semantics { contentDescription = label }
                } else {
                    Modifier
                },
            ),
    )
}

@Suppress("LongParameterList") // One panel's wiring; each argument is used once.
@Composable
private fun Sheet(
    shown: OpenEditor,
    maxHeight: Dp,
    requests: Flow<Unit>,
    requestClose: () -> Unit,
    settled: Boolean,
    onFinishSave: suspend (SavedEntry) -> Unit,
    onClose: () -> Unit,
    content: @Composable (EditorSession) -> Unit,
) {
    val paneTitleText = stringResource(R.string.editor_drawer_title)
    // Per opening: a new one starts collapsed, a rotation keeps the height.
    var expanded by rememberSaveable(shown.session) { mutableStateOf(false) }
    var pulled by remember { mutableFloatStateOf(0f) }
    var total by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { DragThreshold.toPx() }
    val dragState =
        rememberDraggableState { delta ->
            total += delta
            pulled = (pulled + delta).coerceAtLeast(0f)
        }
    val dragModifier =
        Modifier.testTag("drawerHeader").draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = {
                val moved = total
                total = 0f
                when {
                    moved < -threshold && !expanded -> expanded = true
                    moved > threshold && expanded -> expanded = false
                    // Dragging down from the collapsed height asks to close; the editor may ask first, in
                    // which case the panel comes back.
                    moved > threshold -> requestClose()
                }
                animate(pulled, 0f, animationSpec = Motion.spec(Motion.DRAWER_MILLIS)) { value, _ -> pulled = value }
            },
        )
    val session =
        EditorSession(
            id = shown.session,
            target = shown.target,
            closeRequests = requests,
            chrome = DrawerChrome(expanded, settled, dragModifier) { expanded = !expanded },
            onSaved = onFinishSave,
            onClose = onClose,
        )
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, pulled.roundToInt()) }
                .animateContentSize(Motion.spec(Motion.MORPH_MILLIS))
                .heightIn(max = maxHeight)
                .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
                .testTag("drawerSheet")
                // A pane of its own for a screen reader: announced when it appears, and read as one group.
                .semantics {
                    paneTitle = paneTitleText
                    isTraversalGroup = true
                },
        shape = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = Spacing.Xs,
    ) {
        // Above the keyboard and the system bars, with the panel itself running to the screen's edge.
        Box(
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
        ) {
            // Keyed by the opening: nothing remembered by one (a discard question, a scroll) reaches the next.
            key(shown.session) { content(session) }
        }
    }
}

/** The grabber on the panel's header; a screen reader gets the same expand and collapse as an action. */
@Composable
internal fun DragHandle(chrome: DrawerChrome) {
    val label =
        stringResource(if (chrome.expanded) R.string.editor_drawer_collapse else R.string.editor_drawer_expand)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.Sm, bottom = Spacing.Xs)
            .semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(label) {
                            chrome.onToggleExpanded()
                            true
                        },
                    )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(HandleWidth, HandleHeight)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_ALPHA), CircleShape),
        )
    }
}
