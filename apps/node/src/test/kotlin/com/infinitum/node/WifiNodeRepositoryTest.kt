package com.infinitum.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiNodeRepositoryTest {

    private class CountingScanner(
        private val result: () -> List<RawScan>,
    ) : WifiScanSource {
        var calls = 0
        override fun scan(): List<RawScan> {
            calls++
            return result()
        }
    }

    private fun repo(scanner: WifiScanSource, mayScan: Boolean) =
        WifiNodeRepository(scanner, mayScan = { mayScan }, sharingDelegate = FakeNodeRepository())

    @Test
    fun noNetworksBeforeAnyRescan() {
        val repo = repo(CountingScanner { listOf(RawScan("Cafe", 2412, -60, "[ESS]")) }, mayScan = true)
        assertTrue(repo.networks.value.isEmpty())
    }

    @Test
    fun rescanWithoutConsentOrPermissionDoesNotScan() {
        val scanner = CountingScanner { listOf(RawScan("Cafe", 2412, -60, "[ESS]")) }
        val repo = repo(scanner, mayScan = false)
        repo.rescan()
        assertEquals(0, scanner.calls)
        assertTrue(repo.networks.value.isEmpty())
    }

    @Test
    fun rescanWhenAllowedMapsScanResults() {
        val scanner = CountingScanner { listOf(RawScan("Cafe", 2412, -60, "[WPA2][ESS]")) }
        val repo = repo(scanner, mayScan = true)
        repo.rescan()
        assertEquals(1, scanner.calls)
        val cafe = repo.networks.value.single()
        assertEquals("Cafe", cafe.name)
        assertEquals("2.4 GHz", cafe.band)
        assertTrue(cafe.secured)
    }

    @Test
    fun securityExceptionFromScannerGivesEmptyList() {
        val repo = repo(CountingScanner { throw SecurityException("denied") }, mayScan = true)
        repo.rescan()
        assertTrue(repo.networks.value.isEmpty())
    }

    @Test
    fun anyRuntimeExceptionFromScannerGivesEmptyList() {
        val repo = repo(CountingScanner { throw IllegalStateException("radio busy") }, mayScan = true)
        repo.rescan()
        assertTrue(repo.networks.value.isEmpty())
    }

    @Test
    fun withdrawingConsentClearsTheLastScan() {
        var allowed = true
        val scanner = CountingScanner { listOf(RawScan("Cafe", 2412, -60, "[ESS]")) }
        val repo = WifiNodeRepository(scanner, mayScan = { allowed }, sharingDelegate = FakeNodeRepository())
        repo.rescan()
        assertEquals(1, repo.networks.value.size)
        allowed = false
        repo.rescan()
        assertTrue(repo.networks.value.isEmpty())
    }

    @Test
    fun sharingIsDelegated() {
        val repo = repo(CountingScanner { emptyList() }, mayScan = true)
        repo.setSharing(SharingSettings(enabled = true, maxGuests = 99, capMbps = 0))
        val shared = repo.sharing.value
        assertTrue(shared.enabled)
        assertEquals(NodeRules.MAX_GUESTS, shared.maxGuests)
        assertEquals(NodeRules.MIN_CAP_MBPS, shared.capMbps)
    }
}
