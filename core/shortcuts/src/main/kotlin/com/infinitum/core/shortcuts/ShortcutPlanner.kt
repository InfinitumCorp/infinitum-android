package com.infinitum.core.shortcuts

/**
 * One candidate launcher (long-press) shortcut.
 *
 * [deepLink] must use the app's own URI scheme, so a shortcut can only open a screen inside the app.
 * [rank] orders candidates; a higher rank is kept first when the launcher limit applies.
 */
data class AppShortcut(
    val id: String,
    val shortLabel: String,
    val longLabel: String,
    val deepLink: String,
    val rank: Int = 0,
)

/**
 * Pure, offline planning of app shortcuts. No Android types, no network, no disk, no UI.
 *
 * A host app passes its candidates and its own URI scheme; the planner returns the shortcuts that
 * are safe to publish, deduplicated by id, with labels trimmed and capped, ordered by rank and capped
 * at [MAX_SHORTCUTS] (the number launchers reliably show). Invalid candidates are dropped one by one,
 * so a single bad entry never removes the rest.
 */
object ShortcutPlanner {

    const val MAX_SHORTCUTS = 4
    const val MAX_SHORT_LABEL = 10
    const val MAX_LONG_LABEL = 25
    const val MAX_ID_LENGTH = 64

    private val idPattern = Regex("^[a-z][a-z0-9_.-]{0,${MAX_ID_LENGTH - 1}}$")
    private val schemePattern = Regex("^[a-z][a-z0-9+.-]{1,63}$")

    /** True when [scheme] is a usable URI scheme for the app's own deep links (lowercase, no spaces). */
    fun isValidAppScheme(scheme: String): Boolean = schemePattern.matches(scheme)

    /**
     * True when [link] is a deep link inside the app: it starts with `[scheme]://`, has a non-empty
     * path or host, and contains no whitespace or control characters.
     */
    fun isSafeDeepLink(link: String, scheme: String): Boolean {
        if (!isValidAppScheme(scheme)) return false
        if (link.any { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return false
        val prefix = "$scheme://"
        if (!link.startsWith(prefix, ignoreCase = true)) return false
        // "app:///", "app://?x" and "app://#" have neither a host nor a path segment.
        val hostAndPath = link.substring(prefix.length).substringBefore('?').substringBefore('#')
        return hostAndPath.any { it != '/' }
    }

    /** Returns the shortcuts to publish, best first, at most [MAX_SHORTCUTS]. Never throws. */
    fun plan(candidates: List<AppShortcut>, appScheme: String): List<AppShortcut> {
        if (!isValidAppScheme(appScheme)) return emptyList()

        val seen = HashSet<String>()
        val accepted = ArrayList<IndexedValue<AppShortcut>>()

        candidates.withIndex().forEach { indexed ->
            val clean = sanitize(indexed.value, appScheme) ?: return@forEach
            if (seen.add(clean.id)) accepted += IndexedValue(indexed.index, clean)
        }

        return accepted
            .sortedWith(compareByDescending<IndexedValue<AppShortcut>> { it.value.rank }.thenBy { it.index })
            .take(MAX_SHORTCUTS)
            .map { it.value }
    }

    private fun sanitize(shortcut: AppShortcut, scheme: String): AppShortcut? {
        val id = shortcut.id.trim()
        if (!idPattern.matches(id)) return null

        val shortLabel = cleanLabel(shortcut.shortLabel, MAX_SHORT_LABEL) ?: return null
        val longLabel = cleanLabel(shortcut.longLabel, MAX_LONG_LABEL) ?: return null

        val link = shortcut.deepLink.trim()
        if (!isSafeDeepLink(link, scheme)) return null

        return AppShortcut(id, shortLabel, longLabel, link, shortcut.rank)
    }

    /**
     * Turns control characters (C0, DEL and C1) into spaces and drops invisible format characters
     * (bidi overrides, zero-width), so a launcher label cannot render reversed or hide text.
     * Then collapses spaces, trims and caps the length. Blank becomes null.
     */
    internal fun cleanLabel(raw: String, max: Int): String? {
        val stripped = buildString {
            raw.forEach { ch ->
                when {
                    ch.isISOControl() -> append(' ')
                    // U+200D (zero-width joiner) is kept: it glues multi-part emoji together.
                    Character.getType(ch) == Character.FORMAT.toInt() && ch != '\u200D' -> Unit
                    else -> append(ch)
                }
            }
        }
        val collapsed = stripped.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (collapsed.isEmpty()) return null
        if (collapsed.length <= max) return collapsed
        // Never leave half of an emoji (a lone high surrogate) at the end of a launcher label.
        val end = if (collapsed[max - 1].isHighSurrogate()) max - 1 else max
        return collapsed.substring(0, end).trimEnd().ifEmpty { null }
    }
}
