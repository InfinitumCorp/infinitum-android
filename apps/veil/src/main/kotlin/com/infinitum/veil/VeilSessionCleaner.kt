package com.infinitum.veil

import android.webkit.CookieManager
import android.webkit.WebStorage

/**
 * Makes sure cookies and site storage from one Veil session never reach the next one.
 *
 * The Browse screen wipes them when its WebView is disposed, but that never runs when the process
 * is killed (swiped away, low memory, crash). So the leftovers are also wiped when a new process
 * starts, and on sign-out together with the in-memory history.
 *
 * Pure orchestration with the platform wipe injected, so it is unit-tested on the JVM.
 * A failing wipe (WebView provider missing or updating) never blocks start-up or sign-out.
 */
class VeilSessionCleaner(
    private val history: VeilHistory,
    private val wipeWebData: () -> Unit,
) {

    /** Call once per process, before any page is shown. */
    fun onProcessStart() {
        safeWipe()
    }

    /** Forgets the history first, so it is gone even if the web data wipe fails. */
    fun onSignOut() {
        history.clear()
        safeWipe()
    }

    private fun safeWipe() {
        try {
            wipeWebData()
        } catch (_: RuntimeException) {
            // No WebView provider (disabled or mid-update): there is no web data to clear either.
        }
    }
}

/** Platform wipe of WebView cookies and DOM storage. Must run on the main thread. */
internal object VeilWebData {
    fun wipe() {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
    }
}
