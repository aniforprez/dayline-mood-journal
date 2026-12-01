package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.dayline.app.ui.common.EntryMorph
import com.dayline.app.ui.common.EntryMorphOverlay
import com.dayline.app.ui.common.LocalEntryMorph
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.day.parseDateArgument
import com.dayline.app.ui.editor.EditorDrawer
import com.dayline.app.ui.editor.EditorDrawerState
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.editor.SavedEntry
import java.time.Clock
import java.time.LocalDate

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
 * Everything that makes the editor a drawer over the screens: the flight of a saved entry from the editor's text
 * container to its card (in a window above both), the editor sessions (one view model per opening, kept across
 * rotation and saved across process death), and the drawer itself. [screens] is the app under the drawer. The
 * drawer is Material 3's sheet, a window of its own: while it is open it takes Back, touch and TalkBack, so the
 * screens need no hiding of their own.
 *
 * On save the entry is written first; then, with the keyboard gone, the entry flies to its card if the card is on
 * screen (a new entry's card is given a moment to show) while the drawer leaves. With animations off nothing flies.
 */
@Suppress("LongParameterList") // The host's wiring: each argument is one thing it needs from the graph.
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
            // The entry is written (and the keyboard is gone). If its card is in view the entry flies to it, while
            // the drawer, which leaves next, slides down underneath.
            { entry -> morph.fly(entry.id, entry.date, entry.created).let { } }
        }
    CompositionLocalProvider(LocalEntryMorph provides morph) {
        Box(Modifier.fillMaxSize()) {
            // The sheet is a window of its own, so under it nothing is reachable by touch, by Back or by TalkBack.
            screens()
            EditorDrawer(
                state = drawer,
                onFinishSave = onFinishSave,
                onSaveStart = morph::beginSave,
                onSessionEnd = { sessions.release(it) },
                content = editor,
            )
            // The saved entry's flight, in a window above the sheet's (which slides down under it).
            EntryMorphOverlay(morph)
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
            onFlight = { currentOnArm(it) },
        )
    }
}
