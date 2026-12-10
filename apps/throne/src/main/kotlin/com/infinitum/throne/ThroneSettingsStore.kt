package com.infinitum.throne

import android.content.Context

/** App-private settings. Holds only the tile visibility and the VPN preference; no identifiers. */
class ThroneSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("throne_settings", Context.MODE_PRIVATE)

    // A value of the wrong type under either key (older build, damaged file) throws
    // ClassCastException during composition; fall back to defaults instead of crashing every launch.
    fun load(): ThroneSettings = try {
        ThroneSettings(
            hiddenTileIds = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet(),
            vpnPreferred = prefs.getBoolean(KEY_VPN, false),
        )
    } catch (_: RuntimeException) {
        // ClassCastException for a wrong-typed value, or any other storage failure.
        ThroneSettings(hiddenTileIds = emptySet(), vpnPreferred = false)
    }

    fun save(settings: ThroneSettings) {
        try {
            prefs.edit()
                .putStringSet(KEY_HIDDEN, settings.hiddenTileIds.toSet())
                .putBoolean(KEY_VPN, settings.vpnPreferred)
                .apply()
        } catch (_: RuntimeException) {
            // Storage is unavailable: the settings still hold for this process, like the other apps' stores.
        }
    }

    private companion object {
        const val KEY_HIDDEN = "hidden_tiles"
        const val KEY_VPN = "vpn_preferred"
    }
}
