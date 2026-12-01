package com.dayline.app.ui.common

import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import kotlin.math.roundToInt

private val TextFieldCorner = 4.dp
private val CardCorner = 16.dp
private val TimeRowHeight = 22.dp
private const val ENTRY_PREVIEW_LINES = 8

/**
 * Carries a saved entry's text from the editor's text container into the entry's card on the screen below.
 *
 * The cards of that screen report their bounds and colour while they are composed ([cardPositioned]); the screen
 * reports the part of it that can be seen ([visibleArea]: not under the bottom bar); the editor reports its text
 * container (the `source*` properties). On save, [fly] starts a [Flight] if the entry's card is in view (a new
 * entry's card is given up to [Motion.CARD_WAIT_MILLIS] to show); [EntryMorphOverlay] then draws a card-shaped box
 * above everything that grows from the container to the card, and the real card stays invisible until it lands.
 * A card that is new to the screen while a save is under way claims the flight at once ([cardComposed]), so it is
 * hidden from its very first frame. [destinationShows] (is this date on the screen below) only spares a wait for a
 * card that cannot come; [animationsEnabled] is read once per save.
 */
@Stable
class EntryMorph(
    private val animationsEnabled: () -> Boolean,
    private val destinationShows: (LocalDate) -> Boolean,
    private val onFlight: (Long) -> Unit = {},
) {
    /** One card as the screen below reports it. */
    class Card(
        val bounds: Rect,
        val color: Color,
    )

    /** What the editor's text container looked like at the moment of the save. */
    class Source(
        val bounds: Rect,
        val text: String,
        val time: String,
        val color: Color,
    )

    /** The text of entry [id] in the air, from [from]. */
    class Flight(
        val id: Long,
        val from: Source,
    )

    /** The part of the screen below where a card can be seen, in root coordinates; null until it is known. */
    var visibleArea by mutableStateOf<Rect?>(null)

    /** The editor's text container, as the editor reports it; it is read when a flight starts. */
    var sourceBounds by mutableStateOf<Rect?>(null)
    var sourceText by mutableStateOf("")
    var sourceTime by mutableStateOf("")
    var sourceColor by mutableStateOf(Color.Unspecified)

    /** The flight in the air, or null. */
    var flight by mutableStateOf<Flight?>(null)
        private set

    private val cards = mutableStateMapOf<Long, Card>()
    private val hidden = mutableStateListOf<Long>()
    private val seen = HashSet<Long>()
    private var expectingNew by mutableStateOf(false)

    /** A save has begun: a card that shows up now for the first time is probably this entry's. */
    fun beginSave() {
        expectingNew = true
    }

    /** The entry card [id] is composed and is at [bounds] in root coordinates, in [color]. */
    fun cardPositioned(
        id: Long,
        bounds: Rect,
        color: Color,
    ) {
        cards[id] = Card(bounds, color)
    }

    fun cardGone(id: Long) {
        cards.remove(id)
    }

    /** The latest report of the card [id], or null while it is not composed. */
    fun card(id: Long): Card? = cards[id]

    /**
     * A card composes for the first time. While a save is under way it is taken for the saved entry's card and is
     * hidden at once (until the flight lands, or the save turns out to need none). Returns whether it was.
     */
    fun cardComposed(id: Long): Boolean {
        val first = seen.add(id)
        if (first && expectingNew) hidden += id
        return first && expectingNew
    }

    /** Whether the card [id] is invisible because its entry is flying to it. */
    fun isHidden(id: Long): Boolean = id in hidden

    private fun cardVisible(id: Long): Boolean {
        val bounds = cards[id]?.bounds
        val area = visibleArea
        return bounds != null && (area == null || bounds.overlaps(area))
    }

    private suspend fun cardShowsWithinWait(id: Long): Boolean =
        withTimeoutOrNull(Motion.CARD_WAIT_MILLIS) { snapshotFlow { cardVisible(id) }.first { it } } == true

    /**
     * Starts the flight of the saved entry [id] of [date] if it is wanted and its card is in view; a [created] entry
     * has no card yet, so it is given up to [Motion.CARD_WAIT_MILLIS] for one to show. Otherwise the drawer just
     * slides. Returns whether the entry is flying.
     */
    suspend fun fly(
        id: Long,
        date: LocalDate,
        created: Boolean,
    ): Boolean {
        val wanted = animationsEnabled() && destinationShows(date)
        val inView = wanted && (cardVisible(id) || (created && cardShowsWithinWait(id)))
        val bounds = sourceBounds
        val started = inView && bounds != null
        if (started && bounds != null) {
            if (id !in hidden) hidden += id
            flight = Flight(id, Source(bounds, sourceText, sourceTime, sourceColor))
            onFlight(id)
        } else {
            hidden.clear()
        }
        expectingNew = false
        return started
    }

    internal fun landed(landed: Flight) {
        hidden.remove(landed.id)
        if (flight === landed) flight = null
    }
}

/** The morph of the layout; null where there is none (the cards and the editor then report to nobody). */
@Suppress("CompositionLocalAllowlist") // Reaches the editor and the entry cards, far below the layout that owns it.
val LocalEntryMorph = staticCompositionLocalOf<EntryMorph?> { null }

/**
 * Reports this entry card to the [EntryMorph] while it is composed (its bounds, and its [color]), claims a flight
 * that is waiting for a new card, and keeps the card invisible while its entry is flying to it.
 */
@Composable
fun Modifier.entryCard(
    entryId: Long,
    color: Color,
): Modifier {
    val morph = LocalEntryMorph.current ?: return this
    remember(morph, entryId) { morph.cardComposed(entryId) }
    val currentColor by rememberUpdatedState(color)
    DisposableEffect(morph, entryId) { onDispose { morph.cardGone(entryId) } }
    return alpha(if (morph.isHidden(entryId)) 0f else 1f).onGloballyPositioned {
        morph.cardPositioned(entryId, it.boundsOnScreen(), currentColor)
    }
}

/** Where this node is on the screen, whichever window it is in: the editor's sheet and the card are in two. */
fun LayoutCoordinates.boundsOnScreen(): Rect {
    val topLeft = positionOnScreen()
    return Rect(topLeft, Size(size.width.toFloat(), size.height.toFloat()))
}

/** A popup window at the screen's top left corner, as big as the screen. */
private object ScreenOrigin : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}

/** The flight's window takes no focus and no touch (every tap goes to the windows below it) and is not clipped. */
private const val FLIGHT_WINDOW_FLAGS =
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

/**
 * The flight's window: an application window of the activity, added when the flight starts, so it is above every
 * window the activity already has, the editor's sheet (a dialog window) among them. It belongs to the activity, not
 * to the sheet, so it stays while the sheet slides down and goes away, until the entry has landed. Where the
 * activity's token is unknown, an ordinary popup over the window of [view].
 */
private fun flightWindow(view: View): PopupProperties {
    val activityToken = (view.rootView.layoutParams as? WindowManager.LayoutParams)?.token
    return PopupProperties(
        flags = FLIGHT_WINDOW_FLAGS,
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
        windowType =
            if (activityToken != null) {
                WindowManager.LayoutParams.TYPE_APPLICATION
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
            },
        windowToken = activityToken,
    )
}

/**
 * Draws the flight of a saved entry above everything, including the editor's sheet: while a flight runs, a
 * full-screen window that takes neither focus nor touch carries it ([flightWindow]). It draws nothing otherwise.
 * Composed in the activity's own window.
 */
@Composable
fun EntryMorphOverlay(morph: EntryMorph) {
    val flight = morph.flight ?: return
    val view = LocalView.current
    Popup(
        popupPositionProvider = ScreenOrigin,
        properties = remember(view) { flightWindow(view) },
    ) {
        // Where the window is on the screen, read at every placement: the system may move an application window
        // (below the status bar, say) after its first layout, which no layout callback reports.
        val window = LocalView.current
        val location = remember { IntArray(2) }
        val origin = {
            window.getLocationOnScreen(location)
            Offset(location[0].toFloat(), location[1].toFloat())
        }
        Box(Modifier.fillMaxSize()) {
            key(flight) { MorphingCard(flight, morph, origin) }
        }
    }
}

@Composable
private fun MorphingCard(
    flight: EntryMorph.Flight,
    morph: EntryMorph,
    origin: () -> Offset,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(flight) {
        progress.animateTo(1f, Motion.spec(Motion.MORPH_MILLIS))
        // One more frame at the end, so the landed card is drawn before the real one takes over.
        withFrameNanos { }
        morph.landed(flight)
    }
    var lastTo by remember { mutableStateOf<EntryMorph.Card?>(null) }
    val to = morph.card(flight.id)?.also { lastTo = it } ?: lastTo ?: return
    val p = progress.value
    val rect = lerpRect(flight.from.bounds, to.bounds, p)
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(lerp(TextFieldCorner, CardCorner, p))
    val from = flight.from
    val fromColor = if (from.color == Color.Unspecified) colors.surface else from.color
    Box(
        Modifier
            .offset {
                val at = origin()
                IntOffset((rect.left - at.x).roundToInt(), (rect.top - at.y).roundToInt())
            }
            // Decoration only: screen readers never meet it. The tag is for tests.
            .clearAndSetSemantics { testTag = "morphCard" }
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }.clip(shape)
            .background(lerp(fromColor, to.color, p))
            .border(1.dp, colors.outline.copy(alpha = 1f - p), shape),
    ) {
        Column(Modifier.padding(horizontal = Spacing.Md, vertical = lerp(Spacing.Md, Spacing.Sm, p))) {
            // The time line opens up as the box turns into a card.
            Box(
                Modifier.height(lerp(0.dp, TimeRowHeight, p)).clipToBounds(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = from.time,
                    style = DaylineType.time,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.alpha(p),
                )
            }
            Text(
                text = from.text,
                style = DaylineType.entryText,
                maxLines = ENTRY_PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun lerpRect(
    from: Rect,
    to: Rect,
    fraction: Float,
) = Rect(
    lerp(from.left, to.left, fraction),
    lerp(from.top, to.top, fraction),
    lerp(from.right, to.right, fraction),
    lerp(from.bottom, to.bottom, fraction),
)
