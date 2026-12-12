package com.infinitum.core.share

/**
 * Pure, offline interpretation of an incoming Android share (ACTION_SEND / ACTION_SEND_MULTIPLE).
 *
 * Nothing here touches Android types, the network or the disk. A host activity reads the intent
 * extras and passes them in as plain values; this class decides what the app should do with them.
 * Hostile or malformed input never throws: it becomes [ShareKind.NOTHING] or a trimmed, safe result.
 *
 * Only http and https links are ever reported as links. javascript:, file:, content:, intent: and
 * any other scheme are dropped, so a shared string can never become a navigation to an unsafe target.
 */
enum class ShareKind { NOTHING, TEXT, LINK, IMAGE, FILES }

data class ShareRequest(
    val kind: ShareKind,
    /** Sanitized shared text (control characters removed, capped at [ShareIntentParser.MAX_TEXT_CHARS]). */
    val text: String,
    /** First safe http(s) link found in [text], or null. */
    val link: String?,
    /** Number of accepted stream items (images or files), capped at [ShareIntentParser.MAX_ITEMS]. */
    val itemCount: Int,
    /** Stream items beyond the cap that were ignored. */
    val droppedItems: Int,
)

object ShareIntentParser {

    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"

    const val MAX_TEXT_CHARS = 4_000
    const val MAX_ITEMS = 10
    const val MAX_LINK_CHARS = 2_048

    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = charArrayOf('.', ',', ';', ':', '!', '?')
    private val closingToOpening = mapOf(')' to '(', ']' to '[', '}' to '{')

    /**
     * Decides what a share means.
     *
     * @param action the intent action, e.g. [ACTION_SEND]. Anything else yields [ShareKind.NOTHING].
     * @param extraText the EXTRA_TEXT string, or null.
     * @param streamMimeTypes one MIME type per shared stream (empty when text only).
     */
    fun parse(
        action: String?,
        extraText: String?,
        streamMimeTypes: List<String?> = emptyList(),
    ): ShareRequest {
        if (action != ACTION_SEND && action != ACTION_SEND_MULTIPLE) {
            return nothing()
        }

        val text = sanitizeText(extraText)
        val link = firstSafeLink(text)
        val accepted = streamMimeTypes.take(MAX_ITEMS)
        val dropped = (streamMimeTypes.size - accepted.size).coerceAtLeast(0)

        if (accepted.isNotEmpty()) {
            val allImages = accepted.all { isImage(it) }
            return ShareRequest(
                kind = if (allImages) ShareKind.IMAGE else ShareKind.FILES,
                text = text,
                link = link,
                itemCount = accepted.size,
                droppedItems = dropped,
            )
        }

        if (text.isEmpty()) return nothing()

        return ShareRequest(
            kind = if (link != null) ShareKind.LINK else ShareKind.TEXT,
            text = text,
            link = link,
            itemCount = 0,
            droppedItems = 0,
        )
    }

    /**
     * Removes control characters except newline and tab, and bidi override/isolate characters
     * (U+202A..U+202E, U+2066..U+2069) that can make shared text or a link read backwards; trims,
     * and caps the length. Zero-width joiners stay, because emoji sequences need them.
     */
    fun sanitizeText(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                val keep = ch == '\n' || ch == '\t' || (!ch.isISOControl() && !isBidiControl(ch))
                if (keep) append(ch)
            }
        }.trim()
        if (cleaned.length <= MAX_TEXT_CHARS) return cleaned
        // Do not cut an emoji or other supplementary character in half (a lone surrogate is invalid UTF-16).
        val end = if (cleaned[MAX_TEXT_CHARS - 1].isHighSurrogate()) MAX_TEXT_CHARS - 1 else MAX_TEXT_CHARS
        return cleaned.substring(0, end).trimEnd()
    }

    /**
     * Returns the first http(s) URL in [text], with trailing sentence punctuation removed,
     * or null when there is none or it is too long or has no host.
     *
     * A closing bracket at the end is removed only when it has no partner inside the link, so
     * "(see https://example.com/a)" drops the ")" but "https://en.wikipedia.org/wiki/Mercury_(planet)"
     * keeps it and still opens the right page.
     */
    fun firstSafeLink(text: String): String? {
        if (text.isEmpty()) return null
        for (match in urlRegex.findAll(text)) {
            val candidate = trimLinkEnd(match.value)
            if (isSafeHttpUrl(candidate)) return candidate
        }
        return null
    }

    private fun trimLinkEnd(raw: String): String {
        var end = raw.length
        while (end > 0) {
            val last = raw[end - 1]
            val opening = closingToOpening[last]
            val strip = when {
                last in trailingPunctuation -> true
                opening != null -> {
                    val body = raw.substring(0, end)
                    body.count { it == last } > body.count { it == opening }
                }
                else -> false
            }
            if (!strip) break
            end--
        }
        return raw.substring(0, end)
    }

    fun isSafeHttpUrl(url: String): Boolean {
        if (url.isEmpty() || url.length > MAX_LINK_CHARS) return false
        val lower = url.lowercase()
        val schemeEnd = when {
            lower.startsWith("https://") -> 8
            lower.startsWith("http://") -> 7
            else -> return false
        }
        val rest = url.substring(schemeEnd)
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (url.any { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return false
        return isValidAuthority(host)
    }

    /** host, host:port, [ipv6] or [ipv6]:port; port 1..65535; no empty labels. */
    private fun isValidAuthority(authority: String): Boolean {
        if (authority.isEmpty()) return false
        val hostPart: String
        val portPart: String?
        if (authority.startsWith('[')) {
            val close = authority.indexOf(']')
            if (close < 2) return false
            hostPart = authority.substring(1, close)
            val after = authority.substring(close + 1)
            portPart = when {
                after.isEmpty() -> null
                after.startsWith(':') -> after.substring(1)
                else -> return false
            }
            if (!hostPart.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return false
            if (!hostPart.contains(':')) return false
        } else {
            val colon = authority.indexOf(':')
            hostPart = if (colon >= 0) authority.substring(0, colon) else authority
            portPart = if (colon >= 0) authority.substring(colon + 1) else null
            if (hostPart.isEmpty() || hostPart.startsWith('.') || hostPart.endsWith('.')) return false
            if (hostPart.contains("..")) return false
            if (!hostPart.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) return false
            if (hostPart.split('.').any { it.startsWith('-') || it.endsWith('-') }) return false
        }
        if (portPart != null) {
            if (portPart.isEmpty() || portPart.length > 5 || !portPart.all { it in '0'..'9' }) return false
            val port = portPart.toInt()
            if (port !in 1..65535) return false
        }
        return true
    }

    private fun isBidiControl(ch: Char): Boolean = ch in '‪'..'‮' || ch in '⁦'..'⁩'

    private fun isImage(mimeType: String?): Boolean =
        mimeType != null && mimeType.lowercase().startsWith("image/")

    private fun nothing() = ShareRequest(ShareKind.NOTHING, "", null, 0, 0)
}
