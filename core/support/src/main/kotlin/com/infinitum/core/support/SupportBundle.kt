package com.infinitum.core.support

import com.infinitum.core.redact.PiiKind
import com.infinitum.core.redact.PiiRedactor
import com.infinitum.core.redact.SecretRedactor

/**
 * Builds a plain-text support bundle on the device, for the user to review and then share
 * by hand. Nothing is uploaded and no network, disk or clock is touched here.
 *
 * Every section body is run through [SecretRedactor] (tokens, passwords, Authorization values)
 * and [PiiRedactor] before it is written, so credentials, e-mail addresses,
 * phone numbers, IPv4 addresses and card-like numbers never reach the output. The whole bundle
 * is capped at [MAX_BYTES]; sections that would overflow are cut and marked as truncated, and
 * the header is kept whole up to [MAX_HEADER_BYTES].
 */
class SupportBundle private constructor(
    private val header: Map<String, String>,
    private val sections: List<Section>,
) {

    data class Section(val title: String, val body: String)

    /** Result of [render]: the text plus what was removed, so the UI can say so honestly. */
    data class Rendered(
        val text: String,
        val redactions: Map<PiiKind, Int>,
        val truncatedSections: List<String>,
    ) {
        val byteSize: Int get() = text.toByteArray(Charsets.UTF_8).size
    }

    fun render(): Rendered {
        val redactions = linkedMapOf<PiiKind, Int>()
        val truncated = mutableListOf<String>()
        val out = StringBuilder()

        out.appendLine("# Infinitum support bundle")
        // Header values and section titles are redacted too: callers put free text there as well.
        fun redactLine(text: String): String {
            // Capped so a runaway header cannot push the sections out of the size limit.
            val result = PiiRedactor.redact(SecretRedactor.redact(cleanLine(text).take(MAX_LINE_CHARS)))
            result.counts.forEach { (kind, n) -> redactions[kind] = (redactions[kind] ?: 0) + n }
            return result.text
        }
        for ((key, value) in header) {
            val line = "${redactLine(key)}: ${redactLine(value)}\n"
            // Too many header entries must not push the bundle past MAX_BYTES on their own.
            if (out.toByteSize() + line.toByteArray(Charsets.UTF_8).size > MAX_HEADER_BYTES) {
                out.append(TRUNCATED_MARK).append('\n')
                truncated += HEADER_TITLE
                break
            }
            out.append(line)
        }
        out.appendLine()

        for (section in sections) {
            // PiiRedactor refuses inputs over its own limit (returns ""), so cut the body first and
            // report it as truncated rather than letting the whole section silently disappear.
            val body = if (section.body.length > PiiRedactor.MAX_INPUT_CHARS) {
                truncated += section.title
                section.body.take(PiiRedactor.MAX_INPUT_CHARS)
            } else {
                section.body
            }
            // Credentials first (tokens, passwords, Authorization values), then personal data.
            val redacted = PiiRedactor.redact(SecretRedactor.redact(body))
            redacted.counts.forEach { (kind, n) -> redactions[kind] = (redactions[kind] ?: 0) + n }
            val block = buildString {
                appendLine("## ${redactLine(section.title)}")
                appendLine(redacted.text.trimEnd())
                appendLine()
            }
            if (out.toByteSize() + block.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
                out.append(block)
            } else {
                // Reserve the mark plus two newlines (one after the cut text, one after the mark).
                val room = MAX_BYTES - out.toByteSize() - TRUNCATED_MARK.length - 2
                if (room > 0) out.append(takeBytes(block, room)).append('\n')
                out.append(TRUNCATED_MARK).append('\n')
                if (section.title !in truncated) truncated += section.title
                break
            }
        }
        return Rendered(out.toString(), redactions.toMap(), truncated.toList())
    }

    class Builder {
        private val header = linkedMapOf<String, String>()
        private val sections = mutableListOf<Section>()

        /** Adds a `key: value` line to the header. Blank keys are ignored. */
        fun header(key: String, value: String) = apply {
            if (key.isNotBlank()) header[cleanLine(key)] = value
        }

        /** Adds a section. Blank titles are ignored; blank bodies are kept as "(none)". */
        fun section(title: String, body: String) = apply {
            if (title.isNotBlank()) {
                sections += Section(title, body.ifBlank { "(none)" })
            }
        }

        fun build(): SupportBundle = SupportBundle(header.toMap(), sections.toList())
    }

    companion object {
        /** Upper bound on the rendered bundle, in UTF-8 bytes. */
        const val MAX_BYTES = 64 * 1024
        /** Longest header key, header value or section title kept, in characters. */
        const val MAX_LINE_CHARS = 512
        const val TRUNCATED_MARK = "...[truncated: bundle size limit]"
        /** The header (title line plus key/value lines) is cut beyond this many UTF-8 bytes. */
        const val MAX_HEADER_BYTES = 8 * 1024
        /** Name reported in [Rendered.truncatedSections] when header lines were dropped. */
        const val HEADER_TITLE = "(header)"

        fun builder(): Builder = Builder()

        /**
         * Single-line values: every control character (CR, LF, tab, NEL, other C0/C1) and the
         * Unicode line/paragraph separators become spaces, so a header or title cannot forge
         * extra lines in the bundle.
         */
        internal fun cleanLine(value: String): String =
            buildString(value.length) {
                for (c in value) {
                    append(if (c.isISOControl() || c == '\u2028' || c == '\u2029') ' ' else c)
                }
            }.trim()

        private fun StringBuilder.toByteSize(): Int = toString().toByteArray(Charsets.UTF_8).size

        /** Returns the longest prefix of [text] whose UTF-8 encoding fits in [maxBytes]. */
        internal fun takeBytes(text: String, maxBytes: Int): String {
            if (maxBytes <= 0) return ""
            val bytes = text.toByteArray(Charsets.UTF_8)
            if (bytes.size <= maxBytes) return text
            var end = maxBytes
            // Do not split a multi-byte UTF-8 sequence: back off while the next byte is a continuation byte.
            while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
            return String(bytes, 0, end, Charsets.UTF_8)
        }
    }
}
