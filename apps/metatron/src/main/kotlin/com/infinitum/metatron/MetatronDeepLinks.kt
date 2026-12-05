package com.infinitum.metatron

/**
 * Deep links into Metatron's own tabs, for example `com.infinitum.metatron://commands`.
 *
 * Pure JVM logic, no Android types, so it can be unit tested. It is not wired to the
 * manifest or to navigation yet: adding an intent filter and routing would change how the
 * app opens, which this round does not touch. The Cumulus ID `callback` host is deliberately
 * NOT a route here, so an OAuth redirect can never be mistaken for a tab link.
 */
object MetatronDeepLinks {

    const val SCHEME = "com.infinitum.metatron"

    /** Tabs that may be opened from a link. Sign-in is never a link target. */
    private val linkTargets: Map<String, Route> = mapOf(
        "dashboard" to Route.Dashboard,
        "commands" to Route.Commands,
        "assistant" to Route.Assistant,
        "settings" to Route.Settings,
    )

    /**
     * Returns the tab a link opens, or null when the link should be ignored.
     *
     * Refused (null): a missing value, a different scheme, whitespace or control characters,
     * embedded credentials (`user@host`), an unknown or empty host, and the `callback` host.
     * Accepted: the scheme and host in any letter case, an optional trailing slash, a query
     * or fragment after the host (ignored).
     */
    fun resolve(uri: String?): Route? {
        if (uri.isNullOrEmpty()) return null
        if (uri.any { it.isWhitespace() || it.isISOControl() }) return null

        val prefix = "$SCHEME://"
        if (!uri.startsWith(prefix, ignoreCase = true)) return null

        val rest = uri.substring(prefix.length)
        if (rest.contains('@')) return null

        val host = rest
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .lowercase()
        return linkTargets[host]
    }
}
