package com.dayline.app.ui.search

import androidx.compose.ui.text.TextRange
import com.dayline.app.data.SearchText
import java.text.BreakIterator
import java.util.Locale

/** Only this many characters from the start of an entry are searched for marks: more cannot show in a result. */
internal const val HIGHLIGHT_LIMIT = 2_000

/** One original code point and the span of the normalized text it produced (empty for a dropped mark or space). */
private class Piece(
    val start: Int,
    val end: Int,
    val from: Int,
    val to: Int,
    val isDroppedMark: Boolean,
)

/** A text's normalized form and, for each original code point, what it produced there. */
private class Normalized(
    val text: String,
    val pieces: List<Piece>,
)

/**
 * The ranges of [text], as it was written, that match [query]. Search compares normalized text (`searchText`:
 * no accents, no case, ligatures expanded, whitespace collapsed), so each part of the query is found in the
 * normalized text and mapped back: every original character whose normalized output overlaps a match is marked
 * ("ﬁ" for a match on its "i", "ß" for one on its second "s"), an accent mark stays with its letter, and a run of
 * whitespace inside a match is marked whole. Overlapping and touching ranges are merged. Where the character by
 * character normalization would differ from normalizing the whole text (a Greek final sigma), nothing is marked.
 */
fun highlightRanges(
    text: String,
    query: String,
): List<TextRange> {
    val parts = SearchText.parseQuery(query)
    val shown = shownPrefix(text)
    val normalized = if (parts.isEmpty()) null else normalizeWithPieces(shown)
    return if (normalized == null) {
        emptyList()
    } else {
        val matches = parts.flatMap { matchesOf(normalized.text, it) }
        val ranges = merge(matches.mapNotNull { original(it, normalized) })
        val clusters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(shown) }
        merge(ranges.map { wholeClusters(clusters, it) })
    }
}

/** The first [HIGHLIGHT_LIMIT] characters of [text], never ending between the halves of a surrogate pair. */
private fun shownPrefix(text: String): String {
    if (text.length <= HIGHLIGHT_LIMIT) return text
    val end = if (text[HIGHLIGHT_LIMIT - 1].isHighSurrogate()) HIGHLIGHT_LIMIT - 1 else HIGHLIGHT_LIMIT
    return text.substring(0, end)
}

/**
 * [range] widened to whole grapheme clusters, so a skin tone or a ZWJ sequence is marked whole. [clusters] is one
 * iterator, set on the text once for all the ranges.
 */
private fun wholeClusters(
    clusters: BreakIterator,
    range: TextRange,
): TextRange {
    val start = if (clusters.isBoundary(range.start)) range.start else clusters.preceding(range.start)
    val end = if (clusters.isBoundary(range.end)) range.end else clusters.following(range.end)
    return TextRange(start, end)
}

/** [text] normalized one code point at a time, or null if it is empty or that differs from normalizing it whole. */
private fun normalizeWithPieces(text: String): Normalized? {
    val normalized = StringBuilder()
    val pieces = mutableListOf<Piece>()
    var index = 0
    while (index < text.length) {
        val length = Character.charCount(text.codePointAt(index))
        val folded = SearchText.fold(text.substring(index, index + length))
        val from = normalized.length
        for (char in folded) {
            if (!SearchText.isSpace(char)) {
                normalized.append(char)
            } else if (normalized.isNotEmpty() && normalized.last() != ' ') {
                normalized.append(' ')
            }
        }
        pieces += Piece(index, index + length, from, normalized.length, isDroppedMark = folded.isEmpty())
        index += length
    }
    if (normalized.isNotEmpty() && normalized.last() == ' ') normalized.setLength(normalized.length - 1)
    val whole = normalized.toString()
    return if (text.isNotEmpty() && whole == SearchText.normalize(text)) Normalized(whole, pieces) else null
}

/** Every place [part] occurs in [text], overlapping ones included, as ranges of [text]. */
private fun matchesOf(
    text: String,
    part: String,
): List<TextRange> {
    val found = mutableListOf<TextRange>()
    var at = text.indexOf(part)
    while (at >= 0) {
        found += TextRange(at, at + part.length)
        at = text.indexOf(part, at + 1)
    }
    return found
}

/** The original span of the characters that produced the normalized [match], or null if none did. */
private fun original(
    match: TextRange,
    normalized: Normalized,
): TextRange? {
    var start = Int.MAX_VALUE
    var end = -1
    val pieces = normalized.pieces
    // The pieces are in order, so the ones that can overlap [match] are a run that starts at the first piece
    // ending at or after the match's start and stops at the first one starting after its end.
    var low = 0
    var high = pieces.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (pieces[middle].to < match.start) low = middle + 1 else high = middle
    }
    var index = low
    while (index < pieces.size && pieces[index].from <= match.end) {
        val piece = pieces[index++]
        val to = minOf(piece.to, normalized.text.length)
        val overlaps =
            when {
                to > piece.from -> piece.from < match.end && to > match.start
                // A dropped accent or variation selector belongs to the letter before it, so it may touch the end.
                piece.isDroppedMark -> match.start < piece.from && piece.from <= match.end
                // A collapsed space belongs to the match only between its two ends.
                else -> match.start < piece.from && piece.from < match.end
            }
        if (overlaps) {
            start = minOf(start, piece.start)
            end = maxOf(end, piece.end)
        }
    }
    return if (end < 0) null else TextRange(start, end)
}

/** [ranges], in order, with the overlapping and touching ones joined. */
private fun merge(ranges: List<TextRange>): List<TextRange> {
    val merged = mutableListOf<TextRange>()
    ranges.sortedBy { it.start }.forEach { next ->
        val last = merged.lastOrNull()
        if (last != null && next.start <= last.end) {
            merged[merged.lastIndex] = TextRange(last.start, maxOf(last.end, next.end))
        } else {
            merged += next
        }
    }
    return merged
}
