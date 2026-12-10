package com.infinitum.core.search

/**
 * Pure, offline ranking for in-app search over lists (commands, contacts, files, wallets).
 *
 * No network, no disk, no clock, no Android types. Works the same on every device.
 *
 * Matching rules:
 * - The query and each candidate are normalized: trimmed, lowercased (root locale),
 *   Cyrillic `ё` folded to `е`, runs of whitespace collapsed.
 * - The query is split into up to [MAX_TOKENS] tokens. Every token must match the candidate,
 *   otherwise the candidate is dropped.
 * - A token scores higher when it matches the start of a word, then anywhere as a substring,
 *   then as an in-order subsequence (typo-tolerant, e.g. "stg" finds "settings").
 * - An exact whole-candidate match gets a bonus.
 *
 * Inputs are capped: queries at [MAX_QUERY_LENGTH] characters, candidates at [MAX_TEXT_LENGTH]
 * (longer text is cut before scoring, never scanned in full).
 */
object LocalSearch {

    const val MAX_QUERY_LENGTH = 128
    const val MAX_TEXT_LENGTH = 512
    const val MAX_TOKENS = 8

    private const val SCORE_EXACT = 1_000
    private const val SCORE_WORD_PREFIX = 100
    private const val SCORE_SUBSTRING = 50
    private const val SCORE_SUBSEQUENCE = 10

    /** Normalizes free text for matching. Never throws; returns "" for null-like input. */
    fun normalize(raw: String?, maxLength: Int = MAX_TEXT_LENGTH): String {
        if (raw.isNullOrEmpty()) return ""
        // Collapse whitespace before cutting, so leading spaces cannot push the real text past the cap.
        // The input is still bounded first (8x the cap) so a huge string is not split in full.
        val bounded = if (raw.length > maxLength * 8) raw.substring(0, maxLength * 8) else raw
        val collapsed = bounded.lowercase()
            .replace('ё', 'е')
            .trim()
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        return if (collapsed.length > maxLength) collapsed.substring(0, maxLength).trimEnd() else collapsed
    }

    /** Tokens of a normalized query, capped at [MAX_TOKENS]. */
    fun tokens(query: String?): List<String> =
        normalize(query, MAX_QUERY_LENGTH).split(' ').filter { it.isNotEmpty() }.take(MAX_TOKENS)

    /**
     * Score of [candidate] for [query], or `null` when it does not match.
     * Higher is better. An empty query matches everything with score 0.
     */
    fun score(query: String?, candidate: String?): Int? {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return 0
        val text = normalize(candidate)
        if (text.isEmpty()) return null

        var total = 0
        for (token in tokens) {
            val tokenScore = scoreToken(token, text) ?: return null
            total += tokenScore
        }
        if (text == tokens.joinToString(" ")) total += SCORE_EXACT
        return total
    }

    /**
     * Returns the items that match [query], best first. Ties keep their original order.
     * An empty query returns the first [limit] items unchanged.
     */
    fun <T> rank(
        query: String?,
        items: List<T>,
        limit: Int = DEFAULT_LIMIT,
        text: (T) -> String,
    ): List<T> {
        if (limit <= 0 || items.isEmpty()) return emptyList()
        if (tokens(query).isEmpty()) return items.take(limit)
        return items
            .withIndex()
            .mapNotNull { (index, item) ->
                score(query, text(item))?.let { Triple(it, index, item) }
            }
            .sortedWith(compareByDescending<Triple<Int, Int, T>> { it.first }.thenBy { it.second })
            .take(limit)
            .map { it.third }
    }

    const val DEFAULT_LIMIT = 50

    // Java's \s is ASCII-only: also split on no-break and other Unicode spaces (NBSP is common in
    // Russian text and in text pasted from the web), so "Иван<NBSP>Петров" is two words.
    private val WHITESPACE = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]+")

    private fun scoreToken(token: String, text: String): Int? {
        val words = text.split(' ')
        if (words.any { it.startsWith(token) }) return SCORE_WORD_PREFIX
        if (text.contains(token)) return SCORE_SUBSTRING
        if (isSubsequence(token, text)) return SCORE_SUBSEQUENCE
        return null
    }

    private fun isSubsequence(token: String, text: String): Boolean {
        var i = 0
        for (c in text) {
            if (i < token.length && c == token[i]) i++
        }
        return i == token.length
    }
}
