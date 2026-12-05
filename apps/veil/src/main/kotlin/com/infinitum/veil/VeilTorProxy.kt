package com.infinitum.veil

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executor

/**
 * Android side of the Tor proxy seam: applies a loopback HTTP proxy to the WebView process
 * through androidx.webkit ProxyController.
 *
 * Not called by any screen yet. Veil keeps [VeilRules.torRoutingActive] = false until a device
 * check shows traffic really going through Orbot. Calling [apply] alone must not be reported
 * to the person as "Tor on".
 */
object VeilTorProxy {

    /** True only on WebView builds that support the proxy override (Chromium-based WebView). */
    fun isSupported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    /**
     * Routes WebView requests through [endpoint]. Refuses (returns false) when the feature is
     * unsupported, so the caller can show an honest message instead of an unproxied browser.
     * [onApplied] runs on [executor] once the override is in place.
     */
    fun apply(endpoint: VeilProxyEndpoint, executor: Executor, onApplied: () -> Unit): Boolean {
        if (!isSupported()) return false
        val config = ProxyConfig.Builder()
            .addProxyRule(endpoint.asHttpProxyUrl())
            .build()
        ProxyController.getInstance().setProxyOverride(config, executor, onApplied)
        return true
    }

    /** Removes the override. Safe to call when none was set. */
    fun clear(executor: Executor, onCleared: () -> Unit): Boolean {
        if (!isSupported()) return false
        ProxyController.getInstance().clearProxyOverride(executor, onCleared)
        return true
    }
}
