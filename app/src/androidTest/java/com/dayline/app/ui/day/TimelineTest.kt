package com.dayline.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPalette
import com.dayline.app.ui.theme.moodPaletteFor
import com.dayline.app.ui.theme.mutedOnMoodTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

class TimelineTest {
    @get:Rule
    val rule = createComposeRule()

    private val day = LocalDate.of(2026, 11, 23)

    private fun checkin(
        id: Long,
        level: Int,
        hour: Int,
    ) = DayItem.MoodCheckinItem(id, level, LocalTime.of(hour, 0), null)

    private fun entry(
        id: Long,
        text: String,
        hour: Int,
        mood: Int? = null,
    ) = DayItem.EntryItem(EntryEntity(id, day, LocalTime.of(hour, 0), text, Instant.EPOCH, Instant.EPOCH), mood)

    private var background = Color.Unspecified
    private var lineColor = Color.Unspecified
    private var neutralDot = Color.Unspecified
    private var neutralCard = Color.Unspecified
    private var palette = moodPaletteFor(dark = false)

    private fun show(
        items: List<DayItem>,
        direction: LayoutDirection = LayoutDirection.Ltr,
        moodColors: Boolean = true,
        mode: ThemeMode = ThemeMode.LIGHT,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                DaylineTheme(mode, ColorTheme.DAYLINE) {
                    background = MaterialTheme.colorScheme.background
                    lineColor = MaterialTheme.colorScheme.outline
                    neutralDot = mutedOnMoodTint(MaterialTheme.colorScheme)
                    neutralCard = MaterialTheme.colorScheme.surfaceContainer
                    palette = moodPalette()
                    val timeFormat = rememberTimeFormatter()
                    val listModifier =
                        Modifier
                            .size(300.dp, 400.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("timeline")
                    LazyColumn(listModifier) {
                        timelineItems(items, timeFormat, TimelineActions(), moodColors = moodColors)
                    }
                }
            }
        }
    }

    private fun nodeCenter(index: Int): Pair<Float, Float> {
        val node = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)[index].getUnclippedBoundsInRoot()
        return (node.left.value + node.width.value / 2) to (node.top.value + node.height.value / 2)
    }

    @Test
    fun aCheckinNodeIsADrawnMoodFaceInItsMoodColours() {
        show(listOf(checkin(1, 4, 8), checkin(2, 1, 9)))
        // 8dp left of the centre: on the 22dp face's disc, clear of its eyes and mouth.
        val (x, y) = nodeCenter(0)
        assertSame(MoodLevels.of(4)!!.face.disc, pixel(x - 8f, y), "level 4 disc")
        assertSame(MoodLevels.of(1)!!.face.disc, pixel(nodeCenter(1).first - 8f, nodeCenter(1).second), "level 1 disc")
        rule.assertNoEmoji()
    }

    @Test
    fun anEntrysMoodIsADrawnFaceNamedAfterItsLevel() {
        show(listOf(entry(1, "Walked.", 8, mood = 4)))
        rule.onAllNodesWithContentDescription("Good", useUnmergedTree = true).assertCountEquals(1)
        rule.assertNoEmoji()
    }

    @Test
    fun anEntrysDotIsAlwaysTheNeutralColourWhateverItsLinkedMood() {
        show(listOf(entry(1, "Walked.", 8, mood = 5), entry(2, "Lunch.", 9)))
        val (x1, y1) = nodeCenter(0)
        assertSame(neutralDot, pixel(x1, y1), "dot of an entry with a mood")
        val (x2, y2) = nodeCenter(1)
        assertSame(neutralDot, pixel(x2, y2), "dot of an entry with no mood")
    }

    @Test
    fun entriesSitInBorderlessCardsWith16dpCornersTintedByTheirMood() {
        show(listOf(entry(1, "Walked.", 8, mood = 4), entry(2, "Lunch.", 12)))
        val cards = rule.onAllNodesWithTag("entryCard")
        val mood = cards[0].getUnclippedBoundsInRoot()
        // Inside the top padding, clear of the text and of the corner arc.
        assertSame(palette.of(4).soft, pixel(mood.left.value + 20f, mood.top.value + 3f), "mood card")
        assertSame(palette.of(4).soft, pixel(mood.left.value + 16f, mood.top.value + 1f), "card top edge")
        // The corner is rounded away, and nothing (no border) is drawn outside the card.
        assertSame(background, pixel(mood.left.value + 1f, mood.top.value + 1f), "rounded corner")
        assertSame(background, pixel(mood.left.value - 1f, (mood.top.value + mood.bottom.value) / 2), "no border")
        val plain = cards[1].getUnclippedBoundsInRoot()
        assertSame(neutralCard, pixel(plain.left.value + 20f, plain.top.value + 3f), "neutral card")
    }

    @Test
    fun theTimeSits4dpAboveTheText() {
        show(listOf(entry(1, "Walked by the river.", 9)))
        val time = rule.onNodeWithText("9:00", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val text = rule.onNodeWithText("Walked by the river.", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(4f, (text.top - time.bottom).value, 0.75f)
    }

    @Test
    fun aNeutralTimelineHasNoMoodColourAtAll() {
        show(listOf(checkin(1, 4, 8), entry(2, "Walked.", 9, mood = 5)), moodColors = false)
        val (cx, cy) = nodeCenter(0)
        // The 18sp face fills most of the disc; its edge pixel is the face, never a mood's soft tint.
        val edge = pixel(cx - 10.5f, cy)
        (1..5).forEach {
            val soft = palette.of(it).soft
            val distance = abs(soft.red - edge.red) + abs(soft.green - edge.green) + abs(soft.blue - edge.blue)
            assertTrue("level $it tint behind the check-in", distance >= 0.06f)
        }
        val (dx, dy) = nodeCenter(1)
        assertSame(neutralDot, pixel(dx, dy), "entry dot")
        val card = rule.onNodeWithTag("entryCard").getUnclippedBoundsInRoot()
        assertSame(neutralCard, pixel(card.left.value + 20f, card.top.value + 3f), "entry card")
        // Calendar's entries show no mood face either: the journal view leaves mood to the Mood tab.
        rule.onAllNodesWithTag("entryMood", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun moodColoursFollowTheThemeAndTheDotStaysNeutralInDark() {
        show(listOf(checkin(1, 2, 8), entry(2, "Walked.", 9, mood = 3)), mode = ThemeMode.DARK)
        // The drawn face is the same in dark as in light.
        assertSame(MoodLevels.of(2)!!.face.disc, pixel(nodeCenter(0).first - 8f, nodeCenter(0).second), "dark disc")
        assertSame(neutralDot, pixel(nodeCenter(1).first, nodeCenter(1).second), "dark dot")
    }

    /** The colour at [xDp], [yDp] of the 300 x 400dp timeline. */
    private fun pixel(
        xDp: Float,
        yDp: Float,
    ): Color {
        val image = rule.onNodeWithTag("timeline").captureToImage().toPixelMap()
        val density = rule.density.density
        return image[(xDp * density).toInt(), (yDp * density).toInt()]
    }

    private fun assertSame(
        expected: Color,
        actual: Color,
        message: String,
    ) {
        val distance =
            abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
        assertTrue("$message: expected $expected but was $actual", distance < 0.06f)
    }

    private fun assertLineAt(
        xDp: Float,
        yDp: Float,
    ) = assertSame(lineColor, pixel(xDp, yDp), "line at $xDp,$yDp")

    private fun assertNoLineAt(
        xDp: Float,
        yDp: Float,
    ) = assertSame(background, pixel(xDp, yDp), "no line at $xDp,$yDp")

    @Test
    fun theLineRunsOnlyBetweenTheFirstAndTheLastNode() {
        show(listOf(checkin(1, 3, 8), checkin(2, 4, 9), checkin(3, 5, 10)))
        // Rows are 48dp; the nodes sit at 24, 72 and 120dp.
        assertNoLineAt(11f, 4f)
        assertLineAt(11f, 47f)
        assertLineAt(11f, 49f)
        assertLineAt(11f, 95f)
        assertNoLineAt(11f, 143f)
        assertNoLineAt(11f, 200f)
    }

    @Test
    fun aSingleNodeDrawsNoLine() {
        show(listOf(checkin(1, 3, 8)))
        assertNoLineAt(11f, 4f)
        assertNoLineAt(11f, 46f)
    }

    @Test
    fun aSingleEntryDrawsNoLine() {
        show(listOf(entry(1, "Slept well.", 8)))
        assertNoLineAt(11f, 4f)
        assertNoLineAt(11f, 40f)
    }

    @Test
    fun theLineRunsThroughAnEntrysTextAndEntriesAreFilledDotsOnTheLine() {
        show(listOf(entry(1, "Slept well.\n".repeat(3), 8), entry(2, "Lunch.", 12)))
        val first = rule.onAllNodesWithTag("timelineEntry")[0].getUnclippedBoundsInRoot()
        assertLineAt(11f, first.bottom.value - 2f)
        assertLineAt(11f, first.bottom.value + 2f)
        assertNoLineAt(11f, 4f)
        val node = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertEquals(11f, node.left.value + node.width.value / 2, 0.75f)
        assertSame(neutralDot, pixel(11f, node.top.value + node.height.value / 2), "dot")
    }

    @Test
    fun nodesAreCenteredOnTheLineAndCheckinsAndCardsStartAt32dp() {
        show(listOf(checkin(1, 3, 8), entry(2, "Walked by the river.", 9, mood = 5)))
        val nodes = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)
        repeat(2) {
            val node = nodes[it].getUnclippedBoundsInRoot()
            assertEquals("node $it", 11f, node.left.value + node.width.value / 2, 0.75f)
        }
        val summary = rule.onNodeWithText("· Okay", substring = true, useUnmergedTree = true)
        assertEquals(32f, summary.getUnclippedBoundsInRoot().left.value, 0.75f)
        val card = rule.onNodeWithTag("entryCard").getUnclippedBoundsInRoot()
        assertEquals(32f, card.left.value, 0.75f)
        // The text sits 16dp inside its card.
        val text = rule.onNodeWithText("Walked by the river.", useUnmergedTree = true)
        assertEquals(48f, text.getUnclippedBoundsInRoot().left.value, 0.75f)
    }

    @Test
    fun anEntrysDotIsOnTheMirroredLineInRightToLeft() {
        show(listOf(entry(1, "Slept well.", 8, mood = 4), entry(2, "Lunch.", 12)), direction = LayoutDirection.Rtl)
        repeat(2) { assertEquals("dot $it", 300f - 11f, nodeCenter(it).first, 0.75f) }
        // The card is on the line's left, 32dp in from the start edge (the right).
        val card = rule.onAllNodesWithTag("entryCard")[0].getUnclippedBoundsInRoot()
        assertEquals(300f - 32f, card.right.value, 0.75f)
        assertSame(neutralDot, pixel(300f - 11f, nodeCenter(0).second), "mirrored dot")
    }

    @Test
    fun anEntrysDotIsLevelWithItsTimeInsideTheCard() {
        show(listOf(entry(1, "Slept well.", 8), entry(2, "Lunch.", 12)))
        val time = rule.onAllNodesWithText("8:00", substring = true, useUnmergedTree = true)[0]
        val bounds = time.getUnclippedBoundsInRoot()
        assertEquals((bounds.top.value + bounds.bottom.value) / 2, nodeCenter(0).second, 1.5f)
    }

    @Test
    fun rowsKeepA48dpTouchTarget() {
        show(listOf(checkin(1, 3, 8), entry(2, "Walked.", 9)))
        rule.onNodeWithTag("timelineCheckin").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("timelineEntry").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun rightToLeftMirrorsTheLineTheNodesAndTheText() {
        show(listOf(checkin(1, 3, 8), entry(2, "Walked by the river.", 9)), direction = LayoutDirection.Rtl)
        // Below the check-in's disc and above the entry's card, where only the line is.
        assertLineAt(300f - 11f, 44f)
        assertNoLineAt(11f, 44f)
        val node = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertEquals(300f - 11f, node.left.value + node.width.value / 2, 0.75f)
        val text = rule.onNodeWithText("Walked by the river.", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(300f - 48f, text.right.value, 0.75f)
    }

    @Test
    fun theLineAndNodesAreNotSpokenByTalkBack() {
        show(listOf(checkin(1, 3, 8), checkin(2, 4, 9), entry(3, "Walked.", 10)))
        // The node adds no label of its own: the row carries the description.
        val nodes = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(3, nodes.size)
        nodes.forEach {
            assertTrue(SemanticsProperties.ContentDescription !in it.config)
            assertTrue(SemanticsProperties.Text !in it.config)
        }
        rule.onAllNodesWithContentDescription("check-in at", substring = true).assertCountEquals(2)
    }

    @Test
    fun theEntryDotIsWiderAndAnotherColourThanTheLineItSitsOn() {
        show(listOf(entry(1, "Slept well.", 8), entry(2, "Lunch.", 12)))
        val density = rule.density.density
        val first = rule.onAllNodesWithTag("timelineEntry")[0].getUnclippedBoundsInRoot()
        // Just below the first card, between two nodes: only the line is here. Count its width in pixels.
        val y = ((first.bottom.value + 2f) * density).toInt()
        val image = rule.onNodeWithTag("timeline").captureToImage().toPixelMap()
        val linePixels = (0 until (22 * density).toInt()).count { x -> close(image[x, y], lineColor) }
        val lineWidth = linePixels / density
        val dot = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertTrue("dot ${dot.width.value}dp is wider than the line ${lineWidth}dp", dot.width.value > lineWidth + 4f)
        assertTrue("the line is drawn at all: $lineWidth", lineWidth >= 1f)
        assertTrue("dot vs line contrast ${contrast(neutralDot, lineColor)}", contrast(neutralDot, lineColor) >= 1.5f)
    }

    private fun close(
        a: Color,
        b: Color,
    ) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.06f

    @Test
    fun theLineAndNodesAreClearlyVisibleInEveryThemeInLightAndDark() {
        class Colors(
            val name: String,
            val background: Color,
            val line: Color,
            val node: Color,
            val border: Color,
        )

        val seen = mutableListOf<Colors>()
        rule.setContent {
            Column {
                for (theme in ColorTheme.entries) {
                    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                        DaylineTheme(mode, theme) {
                            val scheme = MaterialTheme.colorScheme
                            val name = "$theme $mode"
                            seen +=
                                Colors(
                                    name,
                                    scheme.background,
                                    scheme.outline,
                                    mutedOnMoodTint(scheme),
                                    scheme.outlineVariant,
                                )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        assertTrue(seen.size >= 4)
        seen.forEach {
            assertTrue("line ${it.name}", contrast(it.line, it.background) >= 3f)
            assertTrue("node ${it.name}", contrast(it.node, it.background) >= 3f)
            // The neutral dot stays distinct from the line it sits on, in the Dayline scheme (the wallpaper scheme
            // is the device's own: 1.49 on the test emulator, reported, not asserted).
            if (it.name.startsWith(ColorTheme.DAYLINE.toString())) {
                assertTrue("dot vs line ${it.name}: ${contrast(it.node, it.line)}", contrast(it.node, it.line) >= 1.5f)
            }
            assertTrue("border ${it.name}", contrast(it.border, it.background) >= 1.3f)
        }
    }

    private fun contrast(
        a: Color,
        b: Color,
    ): Float {
        val (hi, lo) = if (a.luminance() > b.luminance()) a to b else b to a
        return (hi.luminance() + 0.05f) / (lo.luminance() + 0.05f)
    }
}
