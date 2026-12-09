package com.infinitum.node

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeConsentControllerTest {

    private class MemoryConsentStore(var saved: NodeAnswers = NodeRules.fromDraft(NodeScope.entries.associateWith { true })) :
        NodeConsentStore {
        override fun load(): NodeAnswers = saved
        override fun save(answers: NodeAnswers) { saved = answers }
    }

    /** Same wiring as NodeContainer: every consent change re-checks sharing. */
    private fun wired(repo: NodeRepository, store: NodeConsentStore) =
        NodeConsentController(store) { answers -> enforceSharingConsent(repo, answers) }

    @Test
    fun revokeAllFromAnyScreenSwitchesSharingOffAtOnce() {
        val repo = FakeNodeRepository(SharingSettings(enabled = true, maxGuests = 3, capMbps = 20))
        val consent = wired(repo, MemoryConsentStore())
        assertTrue(repo.sharing.value.enabled)
        consent.revokeAll()
        assertFalse(repo.sharing.value.enabled)
    }

    @Test
    fun withdrawingShareScopeSwitchesSharingOffButKeepsLimits() {
        val repo = FakeNodeRepository(SharingSettings(enabled = true, maxGuests = 4, capMbps = 25))
        val consent = wired(repo, MemoryConsentStore())
        consent.setAnswer(NodeScope.ShareNetwork, allowed = false)
        assertEquals(SharingSettings(enabled = false, maxGuests = 4, capMbps = 25), repo.sharing.value)
    }

    @Test
    fun everyChangeIsSavedAndReported() {
        val store = MemoryConsentStore()
        var reported: NodeAnswers? = null
        val consent = NodeConsentController(store) { reported = it }
        consent.revokeAll()
        assertEquals(store.saved, reported)
        assertEquals(consent.answers.value, reported)
    }

    @Test
    fun restoredOutOfRangeLimitsAreClampedFromTheStart() {
        val repo = FakeNodeRepository(SharingSettings(enabled = false, maxGuests = 9999, capMbps = -5))
        assertEquals(NodeRules.clampGuests(9999), repo.sharing.value.maxGuests)
        assertEquals(NodeRules.clampCap(-5), repo.sharing.value.capMbps)
    }

    @Test
    fun resetOnSignOutClearsAnswersAndSwitchesSharingOff() {
        val repo = FakeNodeRepository(SharingSettings(enabled = true, maxGuests = 3, capMbps = 20))
        val store = MemoryConsentStore()
        val consent = wired(repo, store)

        consent.reset()

        assertTrue(consent.answers.value.isEmpty())
        assertTrue(store.saved.isEmpty())
        assertFalse(repo.sharing.value.enabled)
    }
}
