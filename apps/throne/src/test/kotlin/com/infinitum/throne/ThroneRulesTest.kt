package com.infinitum.throne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThroneRulesTest {

    private val known = ThroneRules.catalog.map { it.id }.toSet()

    @Test
    fun catalogHoldsOnlyCommercialInfinitumPackages() {
        ThroneRules.catalog.forEach {
            assertTrue(it.packageName, it.packageName.startsWith("com.infinitum."))
        }
        val banned = listOf("aether", "odin", "daemon", "eon", "argus", "defense", "mil")
        ThroneRules.catalog.forEach { tile ->
            banned.forEach { word -> assertFalse(tile.id, tile.id.contains(word)) }
        }
    }

    @Test
    fun catalogIdsAndPackagesAreUnique() {
        assertEquals(ThroneRules.catalog.size, known.size)
        assertEquals(ThroneRules.catalog.size, ThroneRules.catalog.map { it.packageName }.toSet().size)
    }

    @Test
    fun hiddenTilesAreRemovedAndOrderIsKept() {
        val settings = ThroneSettings(hiddenTileIds = setOf("veil", "node"))
        val visible = ThroneRules.visibleTiles(ThroneRules.catalog, settings)
        assertFalse(visible.any { it.id == "veil" || it.id == "node" })
        assertEquals(ThroneRules.catalog.filter { it.id != "veil" && it.id != "node" }, visible)
    }

    @Test
    fun tileLaunchesOnlyWhenInstalled() {
        val metatron = ThroneRules.catalog.first { it.id == "metatron" }
        assertTrue(ThroneRules.isLaunchable(metatron, setOf("com.infinitum.metatron")))
        assertFalse(ThroneRules.isLaunchable(metatron, emptySet()))
    }

    @Test
    fun gridColumnsFollowWidth() {
        assertEquals(3, ThroneRules.gridColumns(320))
        assertEquals(3, ThroneRules.gridColumns(359))
        assertEquals(4, ThroneRules.gridColumns(360))
        assertEquals(4, ThroneRules.gridColumns(411))
    }

    @Test
    fun toggleHidesThenShows() {
        val once = ThroneRules.toggleHidden(ThroneSettings(), "scalvs", known)
        assertEquals(setOf("scalvs"), once.hiddenTileIds)
        val twice = ThroneRules.toggleHidden(once, "scalvs", known)
        assertTrue(twice.hiddenTileIds.isEmpty())
    }

    @Test
    fun unknownTileIdIsIgnored() {
        val settings = ThroneSettings(hiddenTileIds = setOf("hrvst"))
        assertEquals(settings, ThroneRules.toggleHidden(settings, "not-a-tile", known))
    }

    @Test
    fun vpnStatusNeverClaimsEnforcement() {
        listOf(true, false).forEach { preferred ->
            val line = ThroneRules.vpnStatusLine(ThroneSettings(vpnPreferred = preferred))
            assertTrue(line, line.contains("Not enforced in this test build"))
        }
    }
}
