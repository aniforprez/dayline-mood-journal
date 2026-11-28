package com.dayline.app.ui.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.dayline.app.ui.common.EntryMorph
import com.dayline.app.ui.common.LocalEntryMorph
import com.dayline.app.ui.common.LocalSharedTransitionScope
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.day.parseDateArgument
import com.dayline.app.ui.editor.EditorDrawer
import com.dayline.app.ui.editor.EditorDrawerState
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.editor.SavedEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.LocalDate

/** How long the morph may take to start before it is given up on and the entry is simply left unarmed. */
private const val MORPH_START_WAIT_MILLIS = 1_000L

/** The key of the editor sessions' state in the activity's saved state. */
private const val SESSIONS_STATE_KEY = "dayline.editorSessions"

/**
 * Whether the screen at [route] can show a card for an entry of [entryDate]: Home shows today's; a Day shows its own
 * date ([dateArg], today if it is malformed or in the future); the Calendar shows the selected date's in its month
 * view. It spares a new entry's wait for a card that cannot come; the card itself decides the morph.
 */
internal fun morphDestinationShows(
    route: String?,
    dateArg: String?,
    calendarSelected: LocalDate?,
    entryDate: LocalDate,
    today: LocalDate,
): Boolean =
    when (route) {
        Routes.HOME -> entryDate == today
        Routes.DAY_PATTERN -> entryDate == parseDateArgument(dateArg, today)
        Routes.CALENDAR -> calendarSelected != null && entryDate == calendarSelected
        else -> false
    }

/**
 * Everything that makes the editor a drawer over the screens: the shared-transition layout both live in, the morph
 * between the editor's text container and an entry's card, the editor sessions (one view model per opening, kept
 * across rotation and saved across process death), the Back handling, and the drawer itself. [screens] is the app
 * under the drawer; it is hidden from accessibility and from Back while the drawer is open.
 *
 * On save the entry is written first; then the morph is armed if its card is on screen (a new entry's card is
 * given a moment to show), and the drawer leaves. With animations off nothing is armed.
 */
@Suppress("LongParameterList") // The host's wiring: each argument is one thing it needs from the graph.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun EditorDrawerHost(
    drawer: EditorDrawerState,
    navController: NavHostController,
    clock: Clock,
    calendarSelected: () -> LocalDate?,
    onEntryMorph: (entryId: Long) -> Unit,
    editor: @Composable (session: EditorSession) -> Unit,
    sessions: EditorSessions = viewModel(),
    screens: @Composable BoxScope.() -> Unit,
) {
    SessionStateRegistration(sessions)
    val morph = rememberEntryMorph(navController, clock, calendarSelected, onEntryMorph)
    val onFinishSave: suspend (SavedEntry) -> Unit =
        remember(morph) {
            { entry ->
                // The entry is written. If its card is in view, both sides get the shared key and one frame to
                // register it before the drawer starts to leave.
                if (morph.arm(entry.id, entry.date, entry.created)) withFrameNanos { }
            }
        }
    // While the drawer is open Back must close it, not pop the screen under it. The NavHost's own back handler
    // wins over one registered earlier (it is added in the Scaffold's later subcomposition), so the screens get
    // a navigation event dispatcher that is switched off meanwhile; the drawer stays on the activity's own.
    val activityDispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current)
    val screensDispatcher = rememberSwitchableDispatcher(activityDispatcher, enabled = drawer.open == null)
    SharedTransitionLayout {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalEntryMorph provides morph,
            LocalNavigationEventDispatcherOwner provides screensDispatcher,
        ) {
            DisarmWhenDone(morph)
            Box(Modifier.fillMaxSize()) {
                // While the drawer is open, nothing under its scrim is reachable by touch or by TalkBack.
                val behind = if (drawer.open != null) Modifier.semantics { hideFromAccessibility() } else Modifier
                Box(Modifier.fillMaxSize().testTag("behindDrawer").then(behind)) { screens() }
                // Last, so it is above the bar and the + button.
                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides activityDispatcher) {
                    EditorDrawer(
                        state = drawer,
                        onFinishSave = onFinishSave,
                        onSessionEnd = { sessions.release(it) },
                        content = editor,
                    )
                }
            }
        }
    }
}

/**
 * Puts the live editor sessions' state into the activity's saved state, and gives it back (once) after process
 * death. A closed session has no state to save: nothing of it is kept.
 */
@Composable
private fun SessionStateRegistration(sessions: EditorSessions) {
    val registry = LocalSavedStateRegistryOwner.current.savedStateRegistry
    remember(sessions) { sessions.restore(registry.consumeRestoredStateForKey(SESSIONS_STATE_KEY)) }
    DisposableEffect(registry, sessions) {
        registry.registerSavedStateProvider(
            SESSIONS_STATE_KEY,
            object : SavedStateRegistry.SavedStateProvider {
                override fun saveState() = sessions.saveState()
            },
        )
        onDispose { registry.unregisterSavedStateProvider(SESSIONS_STATE_KEY) }
    }
}

/**
 * A navigation event dispatcher below [parent] that is switched on or off with [enabled] in the same frame as the
 * state it follows (a side effect, not a launched effect, so Back never meets the old value).
 */
@Composable
private fun rememberSwitchableDispatcher(
    parent: NavigationEventDispatcherOwner,
    enabled: Boolean,
): NavigationEventDispatcherOwner {
    val dispatcher = remember(parent) { NavigationEventDispatcher(parent = parent.navigationEventDispatcher) }
    SideEffect { dispatcher.isEnabled = enabled }
    DisposableEffect(dispatcher) { onDispose { dispatcher.dispose() } }
    return remember(dispatcher) {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = dispatcher
        }
    }
}

/**
 * The morph of this graph: armed on save when animations are on and the entry's card is in view. The screen under
 * the drawer is read from the current back stack entry and [calendarSelected] at that moment.
 */
@Composable
private fun rememberEntryMorph(
    navController: NavHostController,
    clock: Clock,
    calendarSelected: () -> LocalDate?,
    onArm: (Long) -> Unit,
): EntryMorph {
    val animationsEnabled by rememberUpdatedState(rememberAnimationsEnabled())
    val currentSelected by rememberUpdatedState(calendarSelected)
    val currentOnArm by rememberUpdatedState(onArm)
    return remember(navController, clock) {
        EntryMorph(
            animationsEnabled = { animationsEnabled() },
            destinationShows = { date ->
                navController.currentBackStackEntry?.let {
                    morphDestinationShows(
                        route = it.destination.route,
                        dateArg = it.arguments?.getString(Routes.ARG_DATE),
                        calendarSelected = currentSelected(),
                        entryDate = date,
                        today = LocalDate.now(clock),
                    )
                } == true
            },
            onArmed = { currentOnArm(it) },
        )
    }
}

/** Takes the morph down again once its transition has played, so no card keeps a shared key. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun SharedTransitionScope.DisarmWhenDone(morph: EntryMorph) {
    val armed = morph.armedId
    LaunchedEffect(armed) {
        if (armed == null) return@LaunchedEffect
        withTimeoutOrNull(MORPH_START_WAIT_MILLIS) { snapshotFlow { isTransitionActive }.first { it } }
        snapshotFlow { isTransitionActive }.first { !it }
        morph.disarm()
    }
}
