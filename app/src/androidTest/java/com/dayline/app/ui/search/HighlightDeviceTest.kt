package com.dayline.app.ui.search

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cluster rules of [highlightRanges] on the device's own ICU (the API 37 emulator), not the JDK's as in the
 * unit tests. Older devices, down to API 26, are not covered by an automated run.
 */
class HighlightDeviceTest {
    @Test
    fun aFamilyEmojiIsMarkedAsOneCluster() {
        val family = "👨‍👩‍👧"
        val text = "I $family you"
        assertEquals(listOf(TextRange(2, 2 + family.length)), highlightRanges(text, "👨"))
        assertEquals(listOf(TextRange(2, 2 + family.length)), highlightRanges(text, "👧"))
    }

    @Test
    fun anEmojiWithASkinToneIsMarkedAsOneCluster() {
        val thumbs = "👍🏽"
        val text = "ok $thumbs ok"
        assertEquals(listOf(TextRange(3, 3 + thumbs.length)), highlightRanges(text, "👍"))
        assertEquals(listOf(TextRange(3, 3 + thumbs.length)), highlightRanges(text, "🏽"))
    }
}
