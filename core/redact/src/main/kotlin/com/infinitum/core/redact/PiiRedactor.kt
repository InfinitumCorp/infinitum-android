package com.infinitum.core.redact

/**
 * Pure, offline redaction of personal data in free text (logs, crash messages, feedback drafts).
 *
 * No network, disk, clock or Android types are used. Each match is replaced with a fixed tag
 * such as `[email]`, so the output stays readable. Redaction is idempotent: running it twice
 * gives the same text as running it once, because the tags never match any pattern.
 *
 * Kinds, in the order they are applied:
 * - [PiiKind.CARD]: 13 to 19 digits (optionally grouped by spaces or dashes) that pass the Luhn check.
 * - [PiiKind.EMAIL]: a local part, `@`, and a dotted domain.
 * - [PiiKind.IPV4]: four dotted octets, each 0 to 255.
 * - [PiiKind.PHONE]: an international number starting with `+`, a Russian `8 (xxx) ...` number,
 *   or a grouped 3-3-4 number. Bare digit runs without a `+`, `8` prefix or separators are not phones.
 *   A bare 13 to 19 digit run that happens to pass Luhn is treated as a card, so a timestamp can
 *   occasionally be tagged; this is accepted to avoid missing real card numbers.
 */
enum class PiiKind(val tag: String) {
    CARD("[card]"),
    EMAIL("[email]"),
    IPV4("[ip]"),
    PHONE("[phone]"),
}

data class RedactionResult(
    val text: String,
    val counts: Map<PiiKind, Int>,
) {
    val total: Int get() = counts.values.sum()
    val changed: Boolean get() = total > 0
}

object PiiRedactor {

    /** Inputs longer than this are refused rather than scanned, to bound the work done per call. */
    const val MAX_INPUT_CHARS = 64_000

    private val CARD = Regex("""(?<!\w)(?:\d[ -]?){12,18}\d(?!\w)""")
    private val EMAIL = Regex(
        """(?<![\w.+-])[A-Za-z0-9._%+-]{1,256}@[A-Za-z0-9-]{1,63}(?:\.[A-Za-z0-9-]{1,63})*\.[A-Za-z]{2,24}(?![\w-])""",
    )
    // Octets are matched loosely (zero-padded "192.168.001.010" too) and range-checked in [isIpv4].
    private val IPV4 = Regex("""(?<![\w.])(?:\d{1,3}\.){3}\d{1,3}(?![\w.]*\w)""")
    private val PHONE_INTL = Regex("""(?<![\w+])\+\d(?:[ ().-]{0,2}\d){7,14}(?!\w)""")
    private val PHONE_RU = Regex("""(?<!\w)8[ -]?\(?\d{3}\)?[ -]?\d{3}[ -]?\d{2}[ -]?\d{2}(?!\w)""")
    private val PHONE_GROUPED = Regex("""(?<![\w.])(?:\(\d{3}\)[ .-]?|\d{3}[ .-])\d{3}[ .-]\d{4}(?!\w)""")

    /**
     * Redacts personal data from [input]. Blank input is returned unchanged with zero counts.
     * Input over [MAX_INPUT_CHARS] is refused: the text comes back empty with zero counts, so
     * oversized data is never passed through unscanned.
     */
    fun redact(input: String): RedactionResult {
        if (input.isBlank()) return RedactionResult(input, emptyMap())
        if (input.length > MAX_INPUT_CHARS) return RedactionResult("", emptyMap())

        val counts = linkedMapOf<PiiKind, Int>()
        var text = input
        text = redactCards(text, counts)
        text = replaceMatches(text, PiiKind.EMAIL, EMAIL, counts)
        text = replaceMatches(text, PiiKind.IPV4, IPV4, counts) { isIpv4(it) }
        text = replaceMatches(text, PiiKind.PHONE, PHONE_INTL, counts)
        text = replaceMatches(text, PiiKind.PHONE, PHONE_RU, counts)
        text = replaceMatches(text, PiiKind.PHONE, PHONE_GROUPED, counts)
        return RedactionResult(text, counts.toMap())
    }

    /** Luhn checksum for a string of digits only. Empty or non-digit input is never valid. */
    fun luhnValid(digits: String): Boolean {
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return false
        var sum = 0
        var double = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        return sum % 10 == 0
    }

    private fun isLuhnCard(match: String): Boolean {
        val digits = match.filter { it in '0'..'9' }
        return digits.length in 13..19 && luhnValid(digits)
    }

    private fun isIpv4(match: String): Boolean =
        match.split('.').all { (it.toIntOrNull() ?: 256) in 0..255 }

    /**
     * Card numbers. The pattern is greedy, so "4111 1111 1111 1111 12/25" matches 18 digits that
     * fail Luhn as a whole. When the whole match fails, the longest run of whole digit groups
     * inside it that passes Luhn is redacted instead, so trailing digits cannot hide a card.
     */
    private fun redactCards(text: String, counts: MutableMap<PiiKind, Int>): String {
        var found = 0
        val out = CARD.replace(text) { m ->
            val value = m.value
            if (isLuhnCard(value)) {
                found++
                return@replace PiiKind.CARD.tag
            }
            val groups = Regex("""\d+""").findAll(value).map { it.range }.toList()
            var best: IntRange? = null
            for (i in groups.indices) {
                for (j in i until groups.size) {
                    val span = groups[i].first..groups[j].last
                    if (best != null && span.last - span.first <= best.last - best.first) continue
                    if (isLuhnCard(value.substring(span.first, span.last + 1))) best = span
                }
            }
            if (best == null) {
                value
            } else {
                found++
                value.substring(0, best.first) + PiiKind.CARD.tag + value.substring(best.last + 1)
            }
        }
        if (found > 0) counts[PiiKind.CARD] = (counts[PiiKind.CARD] ?: 0) + found
        return out
    }

    private fun replaceMatches(
        text: String,
        kind: PiiKind,
        regex: Regex,
        counts: MutableMap<PiiKind, Int>,
        accept: (String) -> Boolean = { true },
    ): String {
        var found = 0
        val out = regex.replace(text) { m ->
            if (accept(m.value)) {
                found++
                kind.tag
            } else {
                m.value
            }
        }
        if (found > 0) counts[kind] = (counts[kind] ?: 0) + found
        return out
    }
}
