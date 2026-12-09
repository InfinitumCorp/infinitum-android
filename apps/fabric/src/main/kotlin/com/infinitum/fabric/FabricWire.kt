package com.infinitum.fabric

/**
 * Pure wire encoding and an HTTP-backed [FabricTransport] for the outbox. Nothing here is wired into
 * the demo repository or any screen, so no message leaves the device in this build. Messages are not
 * end-to-end encrypted yet, so this code must not be wired to a real server until that design is reviewed.
 */
object FabricWire {

    /** Encodes one outbox item as a JSON object. Hand-written so unit tests do not depend on android.org.json. */
    fun encodeItem(item: OutboxItem): String = buildString {
        append('{')
        append("\"localId\":").append(item.localId).append(',')
        append("\"conversationId\":").append(jsonString(item.conversationId)).append(',')
        append("\"text\":").append(jsonString(item.text)).append(',')
        append("\"queuedAtMillis\":").append(item.queuedAtMillis)
        append('}')
    }

    /** A JSON string literal with quotes, backslashes and control characters escaped. */
    fun jsonString(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch == '\b' -> append("\\b")
                ch == '\u000C' -> append("\\f")
                ch < ' ' -> append(String.format("\\u%04x", ch.code))
                else -> append(ch)
            }
        }
        append('"')
    }

    /**
     * True only for an https URL with a real host. Plain http is refused so message bodies never travel
     * unencrypted. Whitespace or control characters anywhere, credentials (`user@host`), backslashes,
     * a missing host or a bad port are refused too, so the URL stored by the transport is exactly the
     * one that was checked.
     */
    fun isAcceptableEndpoint(url: String): Boolean {
        if (url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val authority = url.substring("https://".length).substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@')) return false
        val host: String
        val port: String?
        if (authority.startsWith('[')) {
            val close = authority.indexOf(']')
            if (close < 0) return false
            host = authority.substring(0, close + 1)
            val after = authority.substring(close + 1)
            if (after.isNotEmpty() && !after.startsWith(':')) return false
            port = if (after.isEmpty()) null else after.substring(1)
            if (!IPV6_HOST.matches(host)) return false
        } else {
            host = authority.substringBefore(':')
            port = if (authority.contains(':')) authority.substringAfter(':') else null
            if (!NAME_HOST.matches(host)) return false
        }
        if (port != null) {
            val number = port.takeIf { it.length in 1..5 && it.all { c -> c in '0'..'9' } }?.toInt() ?: return false
            if (number !in 1..65535) return false
        }
        return true
    }

    private val NAME_HOST = Regex("[A-Za-z0-9](?:[A-Za-z0-9.-]{0,251}[A-Za-z0-9])?")
    private val IPV6_HOST = Regex("\\[[0-9A-Fa-f:.]{2,45}]")
}

/** Sends the encoded item with an injected HTTP POST. [post] returns the HTTP status code. */
fun interface FabricHttpPost {
    fun post(url: String, jsonBody: String): Int
}

/**
 * A [FabricTransport] that POSTs each item to [endpoint]. Any 2xx status counts as accepted.
 * Construction fails for a non-https endpoint, so an insecure transport cannot be created.
 */
class FabricHttpTransport(
    val endpoint: String,
    private val http: FabricHttpPost,
) : FabricTransport {

    init {
        require(FabricWire.isAcceptableEndpoint(endpoint)) { "Fabric endpoint must be an https URL with a host." }
    }

    override fun send(item: OutboxItem): Boolean {
        val status = http.post(endpoint, FabricWire.encodeItem(item))
        return status in 200..299
    }
}
