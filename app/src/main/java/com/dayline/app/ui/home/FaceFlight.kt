package com.dayline.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.common.rememberAnimationsEnabled
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.moodPalette
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Share of a face's disc that its emoji takes, the same on the prompt's disc and on the timeline's node. */
private const val EMOJI_SHARE = 0.59f

/** Taps that never got their check-in (a failed write) are dropped, oldest first, past this many. */
private const val MAX_PENDING_TAPS = 8

/**
 * Brings a mood tap's face from the prompt to the new check-in's node on the timeline. Decorative only: the
 * check-in is written first, and this starts when the write is done ([checkInAdded]); input is never blocked and
 * each tap gets its own [Flight]. [animationsEnabled] is read at each tap, so with animations off nothing is
 * recorded, no flight starts, and the node simply shows.
 */
@Stable
class FaceFlights(
    private val animationsEnabled: () -> Boolean,
) {
    /** One face in the air, for the check-in [id] of mood [level], from where the face was tapped. */
    class Flight(
        val id: Long,
        val level: Int,
        val from: Rect,
    )

    private class Tap(
        val level: Int,
        val bounds: Rect,
    )

    private val taps = mutableStateListOf<Tap>()
    private val nodes = mutableStateMapOf<Long, Rect>()
    internal val flights = mutableStateListOf<Flight>()

    /** True while a tap waits for its check-in or a face is in the air: rows then report where their node is. */
    val watching: Boolean get() = taps.isNotEmpty() || flights.isNotEmpty()

    /** A face of mood [level] was tapped; [bounds] is where it is, in root coordinates. */
    fun faceTapped(
        level: Int,
        bounds: Rect,
    ) {
        if (!animationsEnabled()) return
        taps += Tap(level, bounds)
        while (taps.size > MAX_PENDING_TAPS) taps.removeAt(0)
    }

    /** The check-in [id] of mood [level] is written; if a face of that mood was tapped, it takes off. */
    fun checkInAdded(
        id: Long,
        level: Int,
    ) {
        // Its node may have claimed the tap already (see nodeComposed).
        if (isFlying(id)) return
        takeOff(id, level)
    }

    private fun takeOff(
        id: Long,
        level: Int,
    ): Boolean {
        val tap = taps.firstOrNull { it.level == level } ?: return false
        taps.remove(tap)
        flights += Flight(id, level, tap.bounds)
        return true
    }

    private val seen = HashSet<Long>()

    /**
     * A check-in row composes its node for the first time. The timeline can show the new check-in before the write
     * call has reported its id, so a node that is new to this screen while a face of its mood is waiting for its
     * check-in claims that tap at once: the flight (and so the node's invisibility) exists from the node's very first
     * frame. [checkInAdded] then finds it already flying. Returns whether it claimed.
     */
    fun nodeComposed(
        id: Long,
        level: Int,
    ): Boolean = seen.add(id) && takeOff(id, level)

    /** Whether a face is on its way to the node of check-in [id]; the node stays invisible until it lands. */
    fun isFlying(id: Long): Boolean = flights.any { it.id == id }

    internal fun nodeBounds(id: Long): Rect? = nodes[id]

    /** A check-in row reports where its node is, in root coordinates. */
    fun nodePositioned(
        id: Long,
        bounds: Rect,
    ) {
        nodes[id] = bounds
    }

    fun nodeGone(id: Long) {
        nodes.remove(id)
    }

    internal fun landed(flight: Flight) {
        flights.remove(flight)
    }
}

/** Whether a check-in node is invisible because a face is flying to it; a semantics hook that tests read. */
val NodeHiddenForFlight = SemanticsPropertyKey<Boolean>("NodeHiddenForFlight")

/** See [NodeHiddenForFlight]. */
var SemanticsPropertyReceiver.nodeHiddenForFlight by NodeHiddenForFlight

/** The flights of the screen shown; null where there is no host (the face then simply is not animated). */
@Suppress("CompositionLocalAllowlist") // Reaches the prompt and the timeline rows, which share no parameters.
val LocalFaceFlights = staticCompositionLocalOf<FaceFlights?> { null }

/** Provides [FaceFlights] to [content] and draws the faces in the air above all of it. */
@Composable
fun FaceFlightHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val enabled by rememberUpdatedState(rememberAnimationsEnabled())
    val flights = remember { FaceFlights { enabled() } }
    Box(modifier) {
        CompositionLocalProvider(LocalFaceFlights provides flights) { content() }
        FaceFlightOverlay(flights)
    }
}

@Composable
private fun FaceFlightOverlay(flights: FaceFlights) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    // No pointer input anywhere in here: nothing under it is ever blocked.
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        flights.flights.toList().forEach { flight -> key(flight) { FlyingFace(flight, flights, origin) } }
    }
}

@Composable
private fun FlyingFace(
    flight: FaceFlights.Flight,
    flights: FaceFlights,
    origin: Offset,
) {
    val progress = remember { Animatable(0f) }
    var lastTo by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(flight) {
        // The node is laid out some time after the write; if it never is (scrolled off, never composed), give up.
        val found =
            withTimeoutOrNull(Motion.NODE_WAIT_MILLIS) {
                snapshotFlow { flights.nodeBounds(flight.id) }.filterNotNull().first()
            }
        if (found != null) {
            progress.animateTo(1f, Motion.spec(Motion.FLIGHT_MILLIS))
            // One more frame at the end, so the landed face is drawn before the real node takes over.
            withFrameNanos { }
        }
        flights.landed(flight)
    }
    val to = flights.nodeBounds(flight.id)?.also { lastTo = it } ?: lastTo ?: return
    val rect = flightRect(flight.from, to, progress.value)
    val mood = MoodLevels.of(flight.level)
    val density = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset((rect.left - origin.x).roundToInt(), (rect.top - origin.y).roundToInt()) }
            // Decoration only: screen readers never meet it. The tag is for tests.
            .clearAndSetSemantics { testTag = "flyingFace" }
            .layout { measurable, _ ->
                val placeable =
                    measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }.background(moodPalette().of(flight.level).soft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = mood?.emoji.orEmpty(), fontSize = with(density) { (rect.width * EMOJI_SHARE).toSp() })
    }
}

/** The face keeps its size over this first share of the flight and shrinks to the node's only near the end. */
private const val KEEPS_SIZE_SHARE = 0.6f

/**
 * The face between [from] and [to] at [fraction]: its centre moves all the way, its size stays that of [from] until
 * [KEEPS_SIZE_SHARE] of the flight is over and then shrinks to that of [to], so the flight reads at full size.
 */
private fun flightRect(
    from: Rect,
    to: Rect,
    fraction: Float,
): Rect {
    val shrink = ((fraction - KEEPS_SIZE_SHARE) / (1f - KEEPS_SIZE_SHARE)).coerceIn(0f, 1f)
    val width = lerp(from.width, to.width, shrink)
    val height = lerp(from.height, to.height, shrink)
    val centerX = lerp(from.center.x, to.center.x, fraction)
    val centerY = lerp(from.center.y, to.center.y, fraction)
    return Rect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
}
