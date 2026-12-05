package com.infinitum.veil

/**
 * A local proxy that Veil could route WebView traffic through once Tor routing is verified.
 * Loopback only: a remote proxy would be a different trust decision and is refused here.
 */
data class VeilProxyEndpoint(val host: String, val port: Int) {

    init {
        require(host in LOOPBACK_HOSTS) { "Veil proxy must run on this device (loopback)." }
        require(port in 1..65535) { "Proxy port must be between 1 and 65535." }
    }

    /** The form a WebView proxy override takes. WebView cannot use a SOCKS proxy. */
    fun asHttpProxyUrl(): String = "http://$host:$port"

    companion object {
        val LOOPBACK_HOSTS: Set<String> = setOf("127.0.0.1", "localhost")

        /** Orbot's HTTP tunnel port (its default). Orbot's SOCKS port cannot be used by WebView. */
        val ORBOT_HTTP_TUNNEL = VeilProxyEndpoint("127.0.0.1", 8118)
    }
}

/** Pure rules for the Tor proxy seam. No Android types, so plain JVM tests cover them. */
object VeilProxyPolicy {

    /**
     * Parses "host:port" typed or stored by the person. Only loopback hosts pass.
     * Returns null when the text is not a usable local endpoint.
     */
    fun parse(text: String): VeilProxyEndpoint? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 64) return null
        if (trimmed.contains("://") || trimmed.contains('@') || trimmed.contains('/')) return null
        val parts = trimmed.split(':')
        if (parts.size != 2) return null
        val host = parts[0].lowercase()
        val port = parts[1].toIntOrNull() ?: return null
        return runCatching { VeilProxyEndpoint(host, port) }.getOrNull()
    }

    /**
     * Tor routing may be reported as active only when a proxy is configured AND the person's
     * device check has verified the route. A configured proxy alone is not enough.
     */
    fun torRoutingReportable(endpoint: VeilProxyEndpoint?, verifiedOnDevice: Boolean): Boolean =
        endpoint != null && verifiedOnDevice
}
