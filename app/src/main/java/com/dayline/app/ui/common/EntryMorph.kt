@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.dayline.app.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/**
 * Decides whether saving an entry morphs the editor's text container into that entry's card, and holds the entry
 * that is morphing. The decision rests on the card itself: the entry cards of the screen under the drawer report
 * their bounds while they are composed ([cardPositioned]), and the screen reports the part of it that can be seen
 * ([visibleArea]: not under the bottom bar). An entry is armed only for a registered card that is in view.
 * [destinationShows] (is this date on the screen below) only spares a wait for a card that cannot come;
 * [animationsEnabled] is read once per save. The cards and the editor take part only while an entry is armed, so no
 * other change of screen can morph a card by accident.
 */
@Stable
class EntryMorph(
    private val animationsEnabled: () -> Boolean,
    private val destinationShows: (LocalDate) -> Boolean,
    private val onArmed: (Long) -> Unit = {},
) {
    /** The entry whose card and editor container share bounds right now, or null. */
    var armedId by mutableStateOf<Long?>(null)
        private set

    /** The part of the screen below where a card can be seen, in root coordinates; null until it is known. */
    var visibleArea by mutableStateOf<Rect?>(null)

    private val cards = mutableStateMapOf<Long, Rect>()

    /** The entry card [id] is composed and is at [bounds] in root coordinates. */
    fun cardPositioned(
        id: Long,
        bounds: Rect,
    ) {
        cards[id] = bounds
    }

    fun cardGone(id: Long) {
        cards.remove(id)
    }

    private fun cardVisible(id: Long): Boolean {
        val bounds = cards[id]
        val area = visibleArea
        return bounds != null && (area == null || bounds.overlaps(area))
    }

    private suspend fun cardShowsWithinWait(id: Long): Boolean =
        withTimeoutOrNull(Motion.CARD_WAIT_MILLIS) { snapshotFlow { cardVisible(id) }.first { it } } == true

    /**
     * Arms the morph for the saved entry [id] of [date] if it is wanted and its card is in view. A [created] entry
     * has no card yet, so it is given up to [Motion.CARD_WAIT_MILLIS] for one to show; otherwise the drawer just
     * slides away. Returns whether the morph is armed.
     */
    suspend fun arm(
        id: Long,
        date: LocalDate,
        created: Boolean,
    ): Boolean {
        if (!animationsEnabled() || !destinationShows(date)) return false
        val inView = cardVisible(id) || (created && cardShowsWithinWait(id))
        if (inView) {
            armedId = id
            onArmed(id)
        }
        return inView
    }

    fun disarm() {
        armedId = null
    }
}

/** Reports this entry card's bounds to the [EntryMorph] while it is composed, so a save can tell it is there. */
@Composable
fun Modifier.entryCard(entryId: Long): Modifier {
    val morph = LocalEntryMorph.current ?: return this
    DisposableEffect(morph, entryId) { onDispose { morph.cardGone(entryId) } }
    return onGloballyPositioned { morph.cardPositioned(entryId, it.boundsInRoot()) }
}

// The three locals below reach the editor and the entry cards, which are many levels below the one layout that
// owns them; passing them through every screen's parameters would touch all of them for one decoration.

/** The morph of the layout; null where there is none (the editor and the cards then do not share bounds). */
@Suppress("CompositionLocalAllowlist")
val LocalEntryMorph = staticCompositionLocalOf<EntryMorph?> { null }

/** The one [SharedTransitionScope] of the layout, which holds the screens and the drawer. */
@Suppress("CompositionLocalAllowlist")
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The visibility scope of the destination or the drawer that is composing. */
@Suppress("CompositionLocalAllowlist")
val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

private data class EntryKey(
    val id: Long,
)

/**
 * Shares this node's bounds with the node of the same [entryId] on the other side: the editor's text container
 * and the entry's card. It does nothing unless that entry is armed ([EntryMorph]), so a card never morphs into
 * anything but the editor it came from. [shape] clips the shared element while it is in flight.
 */
@Composable
fun Modifier.entryMorph(
    entryId: Long?,
    shape: Shape,
): Modifier {
    val morph = LocalEntryMorph.current
    val shared = LocalSharedTransitionScope.current
    val visibility = LocalAnimatedVisibilityScope.current
    val armed = entryId?.takeIf { morph?.armedId == it }
    if (armed == null || shared == null || visibility == null) return this
    return with(shared) {
        sharedBounds(
            sharedContentState = rememberSharedContentState(EntryKey(armed)),
            animatedVisibilityScope = visibility,
            enter = fadeIn(Motion.spec(Motion.MORPH_MILLIS)),
            exit = fadeOut(Motion.spec(Motion.MORPH_MILLIS)),
            boundsTransform = { _, _ -> Motion.spec(Motion.MORPH_MILLIS) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
