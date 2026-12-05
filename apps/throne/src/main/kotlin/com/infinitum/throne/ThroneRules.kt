package com.infinitum.throne

/** A tile on the THRONE][OS test grid. Only commercial Infinitum apps appear here. */
data class ThroneTile(
    val id: String,
    val label: String,
    val packageName: String,
)

/** Settings chosen by the person. Nothing here changes system behaviour in this test build. */
data class ThroneSettings(
    val hiddenTileIds: Set<String> = emptySet(),
    val vpnPreferred: Boolean = false,
)

/** Pure rules for the THRONE][OS test components. No Android code, so every rule is unit-tested on the JVM. */
object ThroneRules {

    /** Commercial Infinitum apps only. No military, defense or internal-tool packages belong in this list. */
    val catalog: List<ThroneTile> = listOf(
        ThroneTile("metatron", "METATRON", "com.infinitum.metatron"),
        ThroneTile("scalvs", "SCALVS", "com.infinitum.scalvs"),
        ThroneTile("architect", "ARCHITECT", "com.infinitum.architect"),
        ThroneTile("cumulus", "Cumulus", "com.infinitum.cumulus"),
        ThroneTile("firmwallet", "FirmWallet", "com.infinitum.firmwallet"),
        ThroneTile("veil", "VEIL", "com.infinitum.veil"),
        ThroneTile("fabric", "Fabric", "com.infinitum.fabric"),
        ThroneTile("spectre", "Spectre", "com.infinitum.spectre"),
        ThroneTile("gnosis", "Gnosis", "com.infinitum.gnosis"),
        ThroneTile("eidetic", "EIDETIC", "com.infinitum.eidetic"),
        ThroneTile("hrvst", "HRVST", "com.infinitum.hrvst"),
        ThroneTile("node", "Node", "com.infinitum.node"),
    )

    /** Tiles the person has not hidden, in catalog order. */
    fun visibleTiles(tiles: List<ThroneTile>, settings: ThroneSettings): List<ThroneTile> =
        tiles.filter { it.id !in settings.hiddenTileIds }

    /** A tile can be opened only when its package is installed. Uninstalled tiles stay visible but disabled. */
    fun isLaunchable(tile: ThroneTile, installedPackages: Set<String>): Boolean =
        tile.packageName in installedPackages

    /** Grid column count for a width in dp. Narrow phones get three columns, everything else four. */
    fun gridColumns(widthDp: Int): Int = if (widthDp < 360) 3 else 4

    /** Toggling a tile hides it if it is shown, and shows it if it is hidden. Unknown ids are ignored. */
    fun toggleHidden(settings: ThroneSettings, tileId: String, knownIds: Set<String>): ThroneSettings {
        if (tileId !in knownIds) return settings
        val hidden = settings.hiddenTileIds.toMutableSet()
        if (!hidden.add(tileId)) hidden.remove(tileId)
        return settings.copy(hiddenTileIds = hidden)
    }

    /** Short status line for the About screen. Honest: this build enforces nothing. */
    fun vpnStatusLine(settings: ThroneSettings): String =
        if (settings.vpnPreferred) {
            "VPN preferred. Not enforced in this test build."
        } else {
            "VPN not preferred. Not enforced in this test build."
        }
}
