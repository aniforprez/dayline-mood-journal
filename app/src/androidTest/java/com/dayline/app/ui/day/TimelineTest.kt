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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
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
    private var primary = Color.Unspecified

    private fun show(
        items: List<DayItem>,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    background = MaterialTheme.colorScheme.background
                    lineColor = MaterialTheme.colorScheme.outline
                    primary = MaterialTheme.colorScheme.primary
                    val timeFormat = rememberTimeFormatter()
                    val listModifier =
                        Modifier
                            .size(300.dp, 400.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("timeline")
                    LazyColumn(listModifier) {
                        timelineItems(items, timeFormat, TimelineActions())
                    }
                }
            }
        }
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
        assertSame(primary, pixel(11f, node.top.value + node.height.value / 2), "dot")
    }

    @Test
    fun nodesAreCenteredOnTheLineAndTextStartsAt32dp() {
        show(listOf(checkin(1, 3, 8), entry(2, "Walked by the river.", 9, mood = 5)))
        val nodes = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)
        repeat(2) {
            val node = nodes[it].getUnclippedBoundsInRoot()
            assertEquals("node $it", 11f, node.left.value + node.width.value / 2, 0.75f)
        }
        val summary = rule.onNodeWithText("· Okay", substring = true, useUnmergedTree = true)
        assertEquals(32f, summary.getUnclippedBoundsInRoot().left.value, 0.75f)
        val text = rule.onNodeWithText("Walked by the river.", useUnmergedTree = true)
        assertEquals(32f, text.getUnclippedBoundsInRoot().left.value, 0.75f)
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
        assertLineAt(300f - 11f, 60f)
        assertNoLineAt(11f, 60f)
        val node = rule.onAllNodesWithTag("timelineNode", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertEquals(300f - 11f, node.left.value + node.width.value / 2, 0.75f)
        val text = rule.onNodeWithText("Walked by the river.", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(300f - 32f, text.right.value, 0.75f)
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
                                Colors(name, scheme.background, scheme.outline, scheme.primary, scheme.outlineVariant)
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
