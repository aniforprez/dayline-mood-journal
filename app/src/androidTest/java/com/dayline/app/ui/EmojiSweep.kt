package com.dayline.app.ui

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.junit.Assert.assertTrue

/** True when [text] holds a pictograph: an emoji, a dingbat or the variation selector that makes one. */
private fun hasEmoji(text: String): Boolean =
    text.codePoints().anyMatch {
        it in PICTOGRAPHS || it in MISC_SYMBOLS || it in DINGBATS || it in ARROWS_AND_SHAPES || it == VARIATION_SELECTOR
    }

private val PICTOGRAPHS = 0x1F000..0x1FAFF
private val MISC_SYMBOLS = 0x2600..0x26FF
private val DINGBATS = 0x2700..0x27BF
private val ARROWS_AND_SHAPES = 0x2B00..0x2BFF
private const val VARIATION_SELECTOR = 0xFE0F

private fun SemanticsNode.texts(): List<String> =
    buildList {
        config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
        config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { add(it) }
        config.getOrNull(SemanticsProperties.EditableText)?.let { add(it.text) }
        children.forEach { addAll(it.texts()) }
    }

/**
 * Fails when any node of the whole screen, merged or not, has an emoji in its text or description. Every window
 * counts: a bottom sheet is a window of its own, with its own root.
 */
fun ComposeTestRule.assertNoEmoji() {
    val offenders =
        onAllNodes(isRoot(), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.texts() }
            .filter { hasEmoji(it) }
    assertTrue("emoji left on screen: $offenders", offenders.isEmpty())
}
