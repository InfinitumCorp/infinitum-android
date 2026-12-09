package com.infinitum.veil

import java.net.URLEncoder

/** Outcome of checking typed or followed input. */
sealed interface NavDecision {
    data class Open(val url: String) : NavDecision
    data class Refused(val reason: String) : NavDecision
}

/**
 * Pure address and navigation rules for the Veil browser shell. No Android types here,
 * so every rule is covered by plain JVM unit tests.
 *
 * Privacy defaults: HTTPS only, no file, intent, javascript or content URLs, no credentials
 * embedded in URLs. Tor routing is NOT active in this build, and [torRoutingActive] says so.
 */
object VeilRules {

    const val START_PAGE = "veil://start"
    const val SEARCH_PREFIX = "https://duckduckgo.com/?q="
    const val MAX_URL_LENGTH = 2048
    const val MAX_HISTORY = 50

    /** Honest status: the shell cannot claim Tor routing until a Tor proxy is wired in. */
    const val torRoutingActive: Boolean = false

    private val schemePattern = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")
    private val hostPattern = Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(:\\d{1,5})?(/.*)?$")

    /** Turns what the person typed into a URL to open, or a reason it was refused. */
    fun decide(input: String): NavDecision {
        val text = input.trim()
        if (text.isEmpty()) return NavDecision.Refused("Enter an address or a search.")
        if (text.length > MAX_URL_LENGTH) return NavDecision.Refused("That input is too long.")

        // "example.com:8443/path" is a host with a port, not a URL with the scheme "example.com".
        if (hostPattern.matches(text) && !text.contains("://")) return checkedOpen("https://$text")

        val scheme = schemePattern.find(text)?.groupValues?.get(1)?.lowercase()
        if (scheme != null) {
            if (scheme != "http" && scheme != "https") {
                return NavDecision.Refused("Veil opens only https pages.")
            }
            // http is upgraded to https; Veil does not load plain http.
            val upgraded = "https" + text.substring(scheme.length)
            return checkedOpen(upgraded)
        }

        if (text.any { it.isWhitespace() }) return search(text)
        if (hostPattern.matches(text)) return checkedOpen("https://$text")
        return search(text)
    }

    /** Checks a URL a page asks to load. Only https and no embedded credentials pass. */
    fun isAllowedNavigation(url: String): Boolean {
        if (url.length > MAX_URL_LENGTH) return false
        // Whitespace and control characters have no place in a page address.
        if (url.any { it.isWhitespace() || it.isISOControl() }) return false
        // Match the scheme without regard to case, then cut exactly that many characters. The
        // scheme must be stripped the same way it was matched, or "HTTPS://user@host" would keep
        // "HTTPS:" as its authority and hide the embedded credentials.
        if (!url.lowercase().startsWith(HTTPS_PREFIX)) return false
        val rest = url.substring(HTTPS_PREFIX.length)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        return authority.isNotEmpty() && !authority.contains('@')
    }

    private const val HTTPS_PREFIX = "https://"

    fun search(query: String): NavDecision {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return NavDecision.Open(SEARCH_PREFIX + encoded)
    }

    private fun checkedOpen(url: String): NavDecision =
        if (isAllowedNavigation(url)) NavDecision.Open(url)
        else NavDecision.Refused("That address is not allowed in Veil.")
}

/** Recent pages, newest first. Consecutive duplicates are collapsed. Kept in memory only. */
class VeilHistory(private val limit: Int = VeilRules.MAX_HISTORY) {

    private val entries = ArrayDeque<String>()

    init {
        require(limit > 0) { "limit must be positive" }
    }

    fun record(url: String) {
        if (entries.firstOrNull() == url) return
        entries.addFirst(url)
        while (entries.size > limit) entries.removeLast()
    }

    fun all(): List<String> = entries.toList()

    fun clear() = entries.clear()
}
