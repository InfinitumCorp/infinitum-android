package com.infinitum.throne

import android.content.Context

/** App-private settings. Holds only the tile visibility and the VPN preference; no identifiers. */
class ThroneSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("throne_settings", Context.MODE_PRIVATE)

    fun load(): ThroneSettings = ThroneSettings(
        hiddenTileIds = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet(),
        vpnPreferred = prefs.getBoolean(KEY_VPN, false),
    )

    fun save(settings: ThroneSettings) {
        prefs.edit()
            .putStringSet(KEY_HIDDEN, settings.hiddenTileIds.toSet())
            .putBoolean(KEY_VPN, settings.vpnPreferred)
            .apply()
    }

    private companion object {
        const val KEY_HIDDEN = "hidden_tiles"
        const val KEY_VPN = "vpn_preferred"
    }
}
