package com.infinitum.core.deeplink

/**
 * One route an app is willing to open from a link, for example `agents/{id}`.
 * Literal segments must match exactly. `{name}` segments capture one value.
 */
data class DeepLinkRoute(val name: String, val pattern: String)

sealed class DeepLinkResult {
    data class Matched(val route: String, val params: Map<String, String>) : DeepLinkResult()
    data class Rejected(val reason: Reason) : DeepLinkResult()
}

enum class Reason {
    Empty,
    TooLong,
    WhitespaceOrControl,
    WrongScheme,
    Credentials,
    MalformedPath,
    UnknownRoute,
    InvalidParam,
    TooManyParams,
}

/**
 * Pure, offline router for an app's own deep links, for example `com.infinitum.scalvs://agents/42`.
 *
 * Pure Kotlin, no Android types, no network, no disk. It is not wired into any manifest or
 * navigation graph yet: an intent filter changes how the app opens, which needs William's call.
 *
 * Rules: the scheme must be the app's own (compared in any letter case). Whitespace, control
 * characters, percent escapes, credentials (`user@host`), empty segments, and `.` or `..` are
 * refused. Captured values must match `[A-Za-z0-9_-]{1,64}`. Query keys must match
 * `[a-z0-9_]{1,32}`, values must match the same value rule, and there are at most 8 of them.
 * A fragment is dropped. A single trailing slash is allowed.
 */
class DeepLinkRouter(
    val appScheme: String,
    private val routes: List<DeepLinkRoute>,
) {
    init {
        require(SCHEME_PATTERN.matches(appScheme)) { "invalid app scheme: $appScheme" }
        routes.forEach { route ->
            require(route.name.isNotBlank()) { "route name must not be blank" }
            val pattern = parsePattern(route.pattern)
            require(pattern != null) { "invalid route pattern: ${route.pattern}" }
            // "x/{id}/{id}" would silently keep only the last value; refuse it up front.
            val names = pattern.filterIsInstance<Segment.Param>().map { it.name }
            require(names.size == names.toSet().size) { "repeated parameter in route pattern: ${route.pattern}" }
        }
    }

    fun resolve(uri: String?): DeepLinkResult {
        if (uri.isNullOrEmpty()) return reject(Reason.Empty)
        if (uri.length > MAX_LENGTH) return reject(Reason.TooLong)
        if (uri.any { it.isWhitespace() || it.isISOControl() }) return reject(Reason.WhitespaceOrControl)

        val prefix = "$appScheme://"
        if (!uri.startsWith(prefix, ignoreCase = true)) return reject(Reason.WrongScheme)

        val rest = uri.substring(prefix.length).substringBefore('#')
        if (rest.contains('@')) return reject(Reason.Credentials)
        if (rest.contains('%')) return reject(Reason.MalformedPath)

        val pathPart = rest.substringBefore('?')
        val queryPart = if (rest.contains('?')) rest.substringAfter('?') else null

        val trimmed = if (pathPart.endsWith('/')) pathPart.dropLast(1) else pathPart
        val segments = if (trimmed.isEmpty()) emptyList() else trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return reject(Reason.MalformedPath)

        val query = parseQuery(queryPart) ?: return reject(Reason.InvalidParam)
        if (query.size > MAX_QUERY_PARAMS) return reject(Reason.TooManyParams)

        for (route in routes) {
            val captured = match(parsePattern(route.pattern) ?: continue, segments) ?: continue
            val params = LinkedHashMap<String, String>(captured)
            if (params.values.any { !VALUE_PATTERN.matches(it) }) return reject(Reason.InvalidParam)
            for ((key, value) in query) {
                if (!QUERY_KEY_PATTERN.matches(key) || !VALUE_PATTERN.matches(value)) {
                    return reject(Reason.InvalidParam)
                }
                params.putIfAbsent(key, value)
            }
            return DeepLinkResult.Matched(route.name, params)
        }
        return reject(Reason.UnknownRoute)
    }

    private fun match(pattern: List<Segment>, segments: List<String>): Map<String, String>? {
        if (pattern.size != segments.size) return null
        val out = LinkedHashMap<String, String>()
        for ((p, s) in pattern.zip(segments)) {
            when (p) {
                is Segment.Literal -> if (p.text != s) return null
                is Segment.Param -> out[p.name] = s
            }
        }
        return out
    }

    /** Returns null when the query is malformed. An empty or missing query is an empty map. */
    private fun parseQuery(query: String?): Map<String, String>? {
        if (query.isNullOrEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) return null
            val key = pair.substringBefore('=', missingDelimiterValue = "")
            val value = if (pair.contains('=')) pair.substringAfter('=') else ""
            if (key.isEmpty() || out.containsKey(key)) return null
            out[key] = value
        }
        return out
    }

    private sealed class Segment {
        data class Literal(val text: String) : Segment()
        data class Param(val name: String) : Segment()
    }

    private fun parsePattern(pattern: String): List<Segment>? {
        if (pattern.isEmpty()) return emptyList()
        val parts = pattern.split('/')
        val out = ArrayList<Segment>(parts.size)
        for (part in parts) {
            when {
                part.startsWith("{") && part.endsWith("}") -> {
                    val name = part.substring(1, part.length - 1)
                    if (!QUERY_KEY_PATTERN.matches(name)) return null
                    out += Segment.Param(name)
                }
                VALUE_PATTERN.matches(part) -> out += Segment.Literal(part)
                else -> return null
            }
        }
        return out
    }

    private fun reject(reason: Reason) = DeepLinkResult.Rejected(reason)

    companion object {
        const val MAX_LENGTH = 512
        const val MAX_QUERY_PARAMS = 8
        private val SCHEME_PATTERN = Regex("[a-z][a-z0-9+.-]{0,127}", RegexOption.IGNORE_CASE)
        private val VALUE_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")
        private val QUERY_KEY_PATTERN = Regex("[a-z0-9_]{1,32}")
    }
}
