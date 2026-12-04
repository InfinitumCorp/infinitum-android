package com.infinitum.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodePermissionsTest {

    private val nearbyOn = mapOf(NodeScope.NearbyWifi to true)
    private val nearbyOff = mapOf(NodeScope.NearbyWifi to false)

    @Test
    fun android13AndNewerUsesNearbyWifiDevices() {
        assertEquals(listOf(NodePermissions.NEARBY_WIFI_DEVICES), NodePermissions.scanPermissions(33))
        assertEquals(listOf(NodePermissions.NEARBY_WIFI_DEVICES), NodePermissions.scanPermissions(35))
    }

    @Test
    fun olderAndroidUsesFineLocation() {
        assertEquals(listOf(NodePermissions.FINE_LOCATION), NodePermissions.scanPermissions(26))
        assertEquals(listOf(NodePermissions.FINE_LOCATION), NodePermissions.scanPermissions(32))
    }

    @Test
    fun noPermissionIsAskedForBeforeNearbyWifiConsent() {
        assertTrue(NodePermissions.missingForScan(35, emptySet(), emptyMap()).isEmpty())
        assertTrue(NodePermissions.missingForScan(26, emptySet(), nearbyOff).isEmpty())
        assertFalse(NodePermissions.scanReady(35, emptySet(), emptyMap()))
    }

    @Test
    fun consentedScanAsksOnlyForWhatIsMissing() {
        assertEquals(
            listOf(NodePermissions.NEARBY_WIFI_DEVICES),
            NodePermissions.missingForScan(35, emptySet(), nearbyOn),
        )
        assertTrue(NodePermissions.missingForScan(35, setOf(NodePermissions.NEARBY_WIFI_DEVICES), nearbyOn).isEmpty())
        assertEquals(
            listOf(NodePermissions.FINE_LOCATION),
            NodePermissions.missingForScan(31, setOf("unrelated.PERMISSION"), nearbyOn),
        )
    }

    @Test
    fun scanIsReadyOnlyWithConsentAndGrant() {
        assertFalse(NodePermissions.scanReady(35, emptySet(), nearbyOn))
        assertTrue(NodePermissions.scanReady(35, setOf(NodePermissions.NEARBY_WIFI_DEVICES), nearbyOn))
        assertFalse(NodePermissions.scanReady(35, setOf(NodePermissions.NEARBY_WIFI_DEVICES), nearbyOff))
    }
}
