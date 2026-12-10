package com.infinitum.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeScanRulesTest {

    private fun scan(ssid: String?, freq: Int = 2412, level: Int = -60, caps: String = "[ESS]") =
        RawScan(ssid, freq, level, caps)

    @Test
    fun bandsFromFrequency() {
        assertEquals("2.4 GHz", WifiScanRules.bandFor(2412))
        assertEquals("5 GHz", WifiScanRules.bandFor(5180))
        assertEquals("6 GHz", WifiScanRules.bandFor(5975))
        assertEquals("Other band", WifiScanRules.bandFor(0))
    }

    @Test
    fun securityFromCapabilities() {
        assertTrue(WifiScanRules.isSecured("[WPA2-PSK-CCMP][ESS]"))
        assertTrue(WifiScanRules.isSecured("[WEP][ESS]"))
        assertTrue(WifiScanRules.isSecured("[SAE][ESS]"))
        assertFalse(WifiScanRules.isSecured("[ESS]"))
        assertFalse(WifiScanRules.isSecured(""))
    }

    @Test
    fun hiddenAndBlankNamesAreDropped() {
        val networks = WifiScanRules.toNetworks(
            listOf(scan(null), scan(""), scan("   "), scan("<unknown ssid>"), scan("Cafe")),
        )
        assertEquals(listOf("Cafe"), networks.map { it.name })
    }

    @Test
    fun sameNameKeepsStrongestAccessPoint() {
        val networks = WifiScanRules.toNetworks(
            listOf(
                scan("Hall", freq = 2412, level = -70, caps = "[ESS]"),
                scan(" Hall ", freq = 5180, level = -45, caps = "[WPA2-PSK][ESS]"),
            ),
        )
        assertEquals(1, networks.size)
        val hall = networks.single()
        assertEquals("Hall", hall.name)
        assertEquals("ssid:Hall", hall.id)
        assertEquals(-45, hall.signalDbm)
        assertEquals("5 GHz", hall.band)
        assertTrue(hall.secured)
    }

    @Test
    fun distinctNamesAllKept() {
        val networks = WifiScanRules.toNetworks(listOf(scan("A", level = -50), scan("B", level = -80)))
        assertEquals(setOf("A", "B"), networks.map { it.name }.toSet())
        assertEquals(listOf("A", "B"), NodeRules.strongestFirst(networks).map { it.name })
    }

    @Test
    fun spoofingCharactersAreStrippedFromNetworkNames() {
        val networks = WifiScanRules.toNetworks(
            listOf(
                scan("Cafe\u202EiFw", level = -60),
                scan("Ca\u200Bfe", level = -40),
                scan("Cafe", level = -70),
                scan("\u200B\u202E", level = -30),
                scan("Lob\nby", level = -55),
            ),
        )
        assertEquals(listOf("CafeiFw", "Cafe", "Lobby"), networks.map { it.name })
        assertEquals(-40, networks.first { it.name == "Cafe" }.signalDbm)
    }
}
