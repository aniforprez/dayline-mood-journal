package com.dayline.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun accentsAndCaseAreFolded() {
        assertEquals("cafe", SearchText.normalize("Café"))
        assertEquals("cafe", SearchText.normalize("CAFÉ"))
        assertEquals("naive", SearchText.normalize("naïve"))
        assertEquals("unicode", SearchText.normalize("Ünïcödé"))
    }

    @Test
    fun decomposedAndComposedFormsAgree() {
        assertEquals(SearchText.normalize("café"), SearchText.normalize("café"))
    }

    @Test
    fun ligaturesAreExpanded() {
        assertEquals("fi", SearchText.normalize("ﬁ"))
    }

    @Test
    fun aPlainEmojiSurvivesNormalizing() {
        assertEquals("good day 🙂", SearchText.normalize("Good Day 🙂"))
    }

    @Test
    fun theEmojiVariationSelectorIsStrippedSoBothHeartsMatch() {
        assertEquals(SearchText.normalize("❤"), SearchText.normalize("❤️"))
        assertEquals("❤", SearchText.normalize("❤️"))
    }

    @Test
    fun joinedAndSkinToneEmojiStillMatchThemselves() {
        val family = "👨‍👩‍👧"
        val thumb = "👍🏽"
        assertEquals(family, SearchText.normalize(family))
        assertEquals(thumb, SearchText.normalize(thumb))
    }

    @Test
    fun germanSharpSAndDotlessIAreFolded() {
        assertEquals(SearchText.normalize("STRASSE"), SearchText.normalize("Straße"))
        assertEquals("strasse", SearchText.normalize("Straße"))
        assertEquals(SearchText.normalize("KIZ"), SearchText.normalize("kız"))
    }

    @Test
    fun whitespaceRunsBecomeOneSpaceAndTheEndsAreTrimmed() {
        assertEquals("walk with sam", SearchText.normalize("  Walk\n\nwith \t Sam \n"))
        assertEquals("a b", SearchText.normalize("a  b"))
    }

    @Test
    fun wordsAreSplitOnWhitespace() {
        assertEquals(listOf("sam", "walk"), SearchText.parseQuery("Sam   WALK"))
        assertEquals(listOf("cafe"), SearchText.parseQuery(" Café "))
    }

    @Test
    fun aQuotedPhraseIsOnePartMixedFreelyWithWords() {
        assertEquals(listOf("walk with", "sam"), SearchText.parseQuery("\"walk with\" sam"))
        assertEquals(listOf("sam", "walk with", "long"), SearchText.parseQuery("sam \"Walk  With\" long"))
    }

    @Test
    fun curlyQuotesWorkLikeStraightOnes() {
        assertEquals(listOf("walk with", "sam"), SearchText.parseQuery("“walk with” sam"))
    }

    @Test
    fun otherQuoteMarksWorkToo() {
        listOf("＂" to "＂", "„" to "“", "«" to "»").forEach { (open, close) ->
            assertEquals(listOf("walk with", "sam"), SearchText.parseQuery("${open}walk with$close sam"))
        }
    }

    @Test
    fun aHugeQueryIsCutToTheLengthCap() {
        val huge = "\"" + "word ".repeat(100_000)
        val parts = SearchText.parseQuery(huge)
        assertEquals(1, parts.size)
        assertTrue(parts.sumOf { it.length } <= SearchText.MAX_QUERY_LENGTH)
        val oneWord = SearchText.parseQuery("a".repeat(100_000))
        assertEquals(SearchText.MAX_QUERY_LENGTH, oneWord.single().length)
    }

    @Test
    fun anUnclosedQuoteTakesTheRestAsThePhrase() {
        assertEquals(listOf("sam", "walk with"), SearchText.parseQuery("sam \"walk with"))
    }

    @Test
    fun emptyQuotesAndBlankQueriesGiveNoParts() {
        assertEquals(emptyList<String>(), SearchText.parseQuery("\"\""))
        assertEquals(emptyList<String>(), SearchText.parseQuery("\" \" “”  "))
        assertEquals(emptyList<String>(), SearchText.parseQuery("   "))
        assertEquals(emptyList<String>(), SearchText.parseQuery(""))
    }

    @Test
    fun repeatedPartsCountOnceAndAtMostSixteenPartsAreKept() {
        assertEquals(listOf("a"), SearchText.parseQuery("a A a"))
        val parts = SearchText.parseQuery((1..20).joinToString(" ") { "w$it" })
        assertEquals((1..SearchText.MAX_PARTS).map { "w$it" }, parts)
        assertEquals(16, SearchText.MAX_PARTS)
    }

    @Test
    fun aPhraseCountsAsOnePartForTheCap() {
        val query = "\"one two three\" " + (1..20).joinToString(" ") { "w$it" }
        val parts = SearchText.parseQuery(query)
        assertEquals(SearchText.MAX_PARTS, parts.size)
        assertEquals("one two three", parts.first())
    }

    @Test
    fun hostileCharactersInsideQuotesStayLiteral() {
        assertEquals(listOf("100% _ \\"), SearchText.parseQuery("\"100% _ \\\""))
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals("", SearchText.normalize(""))
    }
}
