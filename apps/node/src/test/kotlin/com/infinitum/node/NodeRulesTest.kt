package com.infinitum.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeRulesTest {

    private val allOn = NodeScope.entries.associateWith { true }
    private val sharing = SharingSettings(enabled = false, maxGuests = 3, capMbps = 20)
    private val nets = listOf(
        CommunityNetwork("a", "Weak", "2.4 GHz", -80, secured = false),
        CommunityNetwork("b", "Strong", "5 GHz", -45, secured = true),
        CommunityNetwork("c", "Mid", "5 GHz", -65, secured = true),
    )

    @Test
    fun undecidedUntilEveryScopeHasAnAnswer() {
        assertFalse(NodeRules.isDecided(emptyMap()))
        assertFalse(NodeRules.isDecided(mapOf(NodeScope.NearbyWifi to true)))
        assertTrue(NodeRules.isDecided(allOn))
    }

    @Test
    fun everyScopeIsOffUnlessExplicitlyAllowed() {
        NodeScope.entries.forEach { assertFalse(NodeRules.isAllowed(it, emptyMap())) }
        assertFalse(NodeRules.isAllowed(NodeScope.ShareNetwork, mapOf(NodeScope.ShareNetwork to false)))
    }

    @Test
    fun networksStayHiddenWithoutNearbyWifiConsent() {
        assertTrue(NodeRules.visibleNetworks(nets, emptyMap()).isEmpty())
        assertEquals(nets, NodeRules.visibleNetworks(nets, mapOf(NodeScope.NearbyWifi to true)))
    }

    @Test
    fun sharingNeedsShareConsentToTurnOn() {
        assertFalse(NodeRules.canShare(emptyMap()))
        assertEquals(NodeScope.ShareNetwork, NodeRules.shareBlocker(emptyMap()))
        assertNull(NodeRules.shareBlocker(mapOf(NodeScope.ShareNetwork to true)))
        val refused = NodeRules.applySharing(sharing, requested = true, answers = emptyMap())
        assertFalse(refused.enabled)
        val allowed = NodeRules.applySharing(sharing, requested = true, answers = allOn)
        assertTrue(allowed.enabled)
    }

    @Test
    fun turningSharingOffIsAlwaysAllowed() {
        val on = sharing.copy(enabled = true)
        assertFalse(NodeRules.applySharing(on, requested = false, answers = emptyMap()).enabled)
    }

    @Test
    fun guestsAndCapAreClamped() {
        assertEquals(1, NodeRules.clampGuests(0))
        assertEquals(10, NodeRules.clampGuests(99))
        assertEquals(1, NodeRules.clampCap(-5))
        assertEquals(100, NodeRules.clampCap(500))
    }

    @Test
    fun fairShareNeverExceedsCapAndNeverDropsBelowOne() {
        assertEquals(20, NodeRules.fairShareMbps(20, 1))
        assertEquals(6, NodeRules.fairShareMbps(20, 3))
        assertEquals(1, NodeRules.fairShareMbps(1, 10))
        assertEquals(100, NodeRules.fairShareMbps(100, 0))
    }

    @Test
    fun signalLabelsFollowDbmBands() {
        assertEquals("Excellent", NodeRules.signalLabel(-50))
        assertEquals("Good", NodeRules.signalLabel(-60))
        assertEquals("Fair", NodeRules.signalLabel(-70))
        assertEquals("Weak", NodeRules.signalLabel(-71))
    }

    @Test
    fun strongestFirstOrdersBySignal() {
        assertEquals(listOf("b", "c", "a"), NodeRules.strongestFirst(nets).map { it.id })
    }

    @Test
    fun withAnswerAndRevokeAllKeepRulesHonest() {
        val start = mapOf(NodeScope.NearbyWifi to true)
        val next = NodeRules.withAnswer(start, NodeScope.ShareNetwork, false)
        assertEquals(true, next[NodeScope.NearbyWifi])
        assertEquals(mapOf(NodeScope.NearbyWifi to true), start)
        val revoked = NodeRules.revokeAll()
        assertTrue(NodeRules.isDecided(revoked))
        NodeScope.entries.forEach { assertFalse(NodeRules.isAllowed(it, revoked)) }
    }

    @Test
    fun savedSharingOnComesBackOnlyWithShareConsent() {
        val savedOn = SharingSettings(enabled = true, maxGuests = 4, capMbps = 30)
        assertFalse(NodeRules.restoreSharing(savedOn, emptyMap()).enabled)
        assertFalse(NodeRules.restoreSharing(savedOn, mapOf(NodeScope.ShareNetwork to false)).enabled)
        assertTrue(NodeRules.restoreSharing(savedOn, mapOf(NodeScope.ShareNetwork to true)).enabled)
    }

    @Test
    fun restoredSharingIsClampedLikeLiveSettings() {
        val wild = SharingSettings(enabled = false, maxGuests = 0, capMbps = 900)
        val restored = NodeRules.restoreSharing(wild, allOn)
        assertEquals(1, restored.maxGuests)
        assertEquals(100, restored.capMbps)
        assertFalse(restored.enabled)
    }
}
