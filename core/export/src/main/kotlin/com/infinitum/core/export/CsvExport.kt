package com.infinitum.core.export

/**
 * Pure, offline CSV export for user lists (Cumulus file lists, Spectre contacts, Gnosis exports).
 *
 * No network, no disk, no clock, no Android types. The caller decides where the text goes.
 *
 * - Follows RFC 4180: CRLF line endings, fields containing a comma, double quote, CR or LF are
 *   wrapped in double quotes, and embedded quotes are doubled.
 * - Formula-injection guard: a cell whose first character is `=`, `+`, `-`, `@`, TAB or CR is
 *   prefixed with a single quote (full-width `＝ ＋ － ＠` too) so spreadsheet apps show it as text, not as a formula.
 *   Negative numbers written by [Cell.Number] are not prefixed, because they are numbers, not text.
 * - Control characters other than TAB, CR and LF are removed from text cells.
 * - Oversized inputs are refused, never silently truncated: a cell over [MAX_CELL_CHARS] or a table
 *   over [MAX_ROWS] throws [IllegalArgumentException].
 */
object CsvExport {

    const val MAX_CELL_CHARS = 32_000
    const val MAX_ROWS = 100_000

    private const val LINE_BREAK = "\r\n"

    /** One cell value. Text is sanitised; numbers are written as plain digits. */
    sealed class Cell {
        data class Text(val value: String) : Cell()
        data class Number(val value: Long) : Cell()
        data class Flag(val value: Boolean) : Cell()
        object Empty : Cell()
    }

    /** Builds CSV text for a header and rows. Every row must have the same width as the header. */
    fun build(header: List<String>, rows: List<List<Cell>>): String {
        require(header.isNotEmpty()) { "header must have at least one column" }
        require(rows.size <= MAX_ROWS) { "too many rows: ${rows.size} > $MAX_ROWS" }

        val out = StringBuilder()
        out.append(header.joinToString(",") { escape(Cell.Text(it)) })
        for ((index, row) in rows.withIndex()) {
            require(row.size == header.size) {
                "row ${index + 1} has ${row.size} cells, header has ${header.size}"
            }
            out.append(LINE_BREAK)
            out.append(row.joinToString(",") { escape(it) })
        }
        out.append(LINE_BREAK)
        return out.toString()
    }

    /** Renders one cell as CSV text, quoting and guarding it as needed. */
    fun escape(cell: Cell): String = when (cell) {
        is Cell.Empty -> ""
        is Cell.Number -> cell.value.toString()
        is Cell.Flag -> if (cell.value) "true" else "false"
        is Cell.Text -> quote(guard(sanitise(cell.value)))
    }

    /** Removes control characters that break spreadsheets (keeps TAB, CR and LF) and checks length. */
    internal fun sanitise(raw: String): String {
        require(raw.length <= MAX_CELL_CHARS) {
            "cell too long: ${raw.length} > $MAX_CELL_CHARS characters"
        }
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            val isControl = code < 0x20 && ch != '\t' && ch != '\r' && ch != '\n'
            // C1 controls (NEL and friends) are never real text either.
            if (!isControl && code != 0x7F && code !in 0x80..0x9F) sb.append(ch)
        }
        return sb.toString()
    }

    /** Prefixes a single quote when the first character could start a spreadsheet formula. */
    internal fun guard(value: String): String {
        // A leading zero-width, bidi or line-separator character can be ignored by the spreadsheet,
        // so the formula check looks at the first visible character. The text itself is kept.
        val first = value.firstOrNull { !isInvisibleFormat(it.code) } ?: return value
        return when (first) {
            '=', '+', '-', '@', '\t', '\r' -> "'$value"
            // Full-width forms: some spreadsheet locales normalise these to the ASCII formula starters.
            '＝', '＋', '－', '＠' -> "'$value"
            else -> value
        }
    }

    private fun isInvisibleFormat(code: Int): Boolean =
        code in 0x200B..0x200F || code == 0x2028 || code == 0x2029 ||
            code in 0x202A..0x202E || code in 0x2060..0x2064 || code == 0xFEFF

    /** Wraps the value in quotes when it contains a special character, doubling embedded quotes. */
    internal fun quote(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}
