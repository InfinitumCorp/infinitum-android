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

    /** True only for an https URL with a host. Plain http is refused so message bodies never travel unencrypted. */
    fun isAcceptableEndpoint(url: String): Boolean {
        val lower = url.trim()
        if (!lower.startsWith("https://", ignoreCase = true)) return false
        val rest = lower.substring("https://".length)
        val host = rest.substringBefore('/').substringBefore('?')
        return host.isNotEmpty() && !host.contains(' ')
    }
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
