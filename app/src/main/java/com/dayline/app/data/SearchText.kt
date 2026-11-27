package com.dayline.app.data

import java.text.Normalizer
import java.util.Locale

private val Marks = Regex("\\p{M}+")
private val Whitespace = Regex("[\\p{Z}\\s]+")

// Straight, curly, full-width, low-9 and guillemets: any of them opens or closes a phrase.
private const val QUOTES = "\"“”＂„«»"

/**
 * The form of text that search compares: no accents, no case, ligatures expanded, whitespace runs collapsed.
 *
 * Changing this requires a DB migration that recomputes `entries.searchText`.
 */
object SearchText {
    /** The most parts (words or phrases) of a query that are used; more are ignored. */
    const val MAX_PARTS = 16

    /** Only the first this-many characters of a query are used, far below SQLite's LIKE pattern size limit. */
    const val MAX_QUERY_LENGTH = 500

    /**
     * NFKD, then marks removed (accents, and the emoji variation selector, so "❤" and "❤️" match), then lower
     * case, then "ß" to "ss" and dotless "ı" to "i", then every whitespace run to one space, then trimmed:
     * "Café" and "CAFE" both become "cafe".
     */
    fun normalize(text: String): String = fold(text).replace(Whitespace, " ").trim()

    /**
     * [normalize] without collapsing and trimming whitespace: accents, case and ligatures only. Folding a text one
     * character at a time (to map a match back onto the original) agrees with folding it whole, except in the few
     * places case folding looks at neighbours (a Greek final sigma).
     */
    fun fold(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFKD)
            .replace(Marks, "")
            .lowercase(Locale.ROOT)
            .replace("ß", "ss")
            .replace("ı", "i")

    /** Whether [char] is whitespace as [normalize] sees it. */
    fun isSpace(char: Char): Boolean = Whitespace.matches(char.toString())

    /**
     * The parts of a query, each normalized, for an AND search: words split on whitespace, and text in double
     * quotes (straight or curly) as one phrase. An unclosed quote takes the rest of the query; empty parts are
     * dropped, repeats count once, at most [MAX_PARTS] are kept, and only the first [MAX_QUERY_LENGTH] characters
     * of [query] are read.
     */
    fun parseQuery(query: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var inPhrase = false

        fun flush() {
            normalize(current.toString()).takeIf { it.isNotEmpty() }?.let(parts::add)
            current.clear()
        }
        for (char in query.take(MAX_QUERY_LENGTH)) {
            when {
                char in QUOTES -> {
                    flush()
                    inPhrase = !inPhrase
                }
                char.isWhitespace() && !inPhrase -> flush()
                else -> current.append(char)
            }
        }
        flush()
        return parts.distinct().take(MAX_PARTS)
    }
}
