package com.dayline.app.ui.search

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightTest {
    private fun ranges(
        text: String,
        query: String,
    ) = highlightRanges(text, query)

    private fun marked(
        text: String,
        query: String,
    ) = ranges(text, query).map { text.substring(it.start, it.end) }

    @Test
    fun anAccentedWordIsMarkedWhole() {
        assertEquals(listOf("Café"), marked("A Café visit", "cafe"))
        assertEquals(listOf(TextRange(2, 6)), ranges("A Café visit", "CAFE"))
    }

    @Test
    fun aDecomposedAccentStaysWithItsLetter() {
        val text = "Café time"
        assertEquals(listOf(TextRange(0, 5)), ranges(text, "cafe"))
    }

    @Test
    fun aLigatureIsMarkedWholeEvenForAPartOfItsExpansion() {
        assertEquals(listOf("ﬁne"), marked("ﬁne day", "fine"))
        assertEquals(listOf("ﬁ"), marked("ﬁne day", "fi"))
        assertEquals(listOf("ﬁ"), marked("ﬁne day", "i"))
        assertEquals(listOf("ne"), marked("ﬁne day", "ne"))
    }

    @Test
    fun anEszettExpandsToTwoLettersAndIsMarkedWhole() {
        assertEquals(listOf("Straße"), marked("Straße", "strasse"))
        assertEquals(listOf("aß"), marked("Straße", "ass"))
        assertEquals(listOf("ße"), marked("Straße", "sse"))
    }

    @Test
    fun anEmojiIsMarkedWithBothHalvesOfItsSurrogatePair() {
        val text = "Ate 🍕 and 🍕 again"
        assertEquals(listOf(TextRange(4, 6), TextRange(11, 13)), ranges(text, "🍕"))
    }

    @Test
    fun aVariationSelectorIsMarkedWithItsEmoji() {
        val text = "I ❤️ it"
        assertEquals(listOf(TextRange(2, 4)), ranges(text, "❤"))
        assertEquals(listOf(TextRange(2, 4)), ranges(text, "❤️"))
    }

    @Test
    fun everyWordOfTheQueryIsMarkedWhereverItAppears() {
        assertEquals(listOf("Sam", "walk"), marked("Sam went for a walk", "walk sam"))
        assertEquals(listOf("Sam", "Sam"), marked("Sam and Sam", "SAM"))
    }

    @Test
    fun aQuotedPhraseIsMarkedAsOneRange() {
        assertEquals(listOf("long walk"), marked("A long walk, a long day", "\"long walk\""))
    }

    @Test
    fun aRunOfWhitespaceInsideAMatchIsMarkedWhole() {
        assertEquals(listOf("long   walk"), marked("A long   walk", "\"long walk\""))
    }

    @Test
    fun touchingAndOverlappingMatchesMergeIntoOneRange() {
        assertEquals(listOf("walking"), marked("walking", "walk king"))
        assertEquals(listOf("abcd"), marked("abcd", "abc bcd"))
    }

    @Test
    fun noMatchOrABlankQueryMarksNothing() {
        assertEquals(emptyList<TextRange>(), ranges("Slept well", "xyz"))
        assertEquals(emptyList<TextRange>(), ranges("Slept well", "   "))
        assertEquals(emptyList<TextRange>(), ranges("", "a"))
    }

    @Test
    fun aLongEntryIsMarkedOnlyInItsShownPrefixAndQuickly() {
        val text = "e".repeat(5_000)
        val start = System.nanoTime()
        val found = ranges(text, "e")
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $millis ms", millis < 1_000)
        assertEquals(listOf(TextRange(0, HIGHLIGHT_LIMIT)), found)
    }

    @Test
    fun aMatchBeyondTheShownPrefixIsNotMarked() {
        val text = "a".repeat(HIGHLIGHT_LIMIT + 10) + " needle"
        assertEquals(emptyList<TextRange>(), ranges(text, "needle"))
    }

    @Test
    fun aPrefixCutThroughASurrogatePairDoesNotCrashOrSplitIt() {
        val text = "a".repeat(HIGHLIGHT_LIMIT - 1) + "🍕 pizza"
        val found = ranges(text, "a")
        assertTrue(found.all { it.end <= HIGHLIGHT_LIMIT - 1 })
    }

    @Test
    fun aFinalSigmaFallsBackToNoMarksWithoutCrashing() {
        // Whole-text lower-casing gives "οδος" (final ς); one code point at a time would give "οδοσ".
        assertEquals(emptyList<TextRange>(), ranges("ΟΔΟΣ", "οδος"))
        assertEquals(emptyList<TextRange>(), ranges("ΟΔΟΣ", "οδ"))
    }

    @Test
    fun aFamilyEmojiIsMarkedAsOneCluster() {
        val family = "👨‍👩‍👧"
        val text = "I $family you"
        assertEquals(listOf(TextRange(2, 2 + family.length)), ranges(text, "👨"))
        assertEquals(listOf(TextRange(2, 2 + family.length)), ranges(text, "👧"))
    }

    @Test
    fun anEmojiWithASkinToneIsMarkedAsOneCluster() {
        val thumbs = "👍🏽"
        val text = "ok $thumbs ok"
        assertEquals(listOf(TextRange(3, 3 + thumbs.length)), ranges(text, "👍"))
        assertEquals(listOf(TextRange(3, 3 + thumbs.length)), ranges(text, "🏽"))
    }

    @Test
    fun noMatchEverSplitsASurrogatePair() {
        val text = "x 🍕🍔🍟 y"
        listOf("🍕", "🍔", "🍟", "x", "y", "🍕🍔", "\uD83C").forEach { query ->
            ranges(text, query).forEach {
                assertTrue("$query start", it.start == 0 || !text[it.start].isLowSurrogate())
                assertTrue("$query end", it.end == text.length || !text[it.end].isLowSurrogate())
            }
        }
    }

    @Test
    fun leadingAndTrailingWhitespaceDoesNotShiftTheRanges() {
        assertEquals(listOf(TextRange(3, 7)), ranges("  \tWalk  ", "walk"))
    }
}
