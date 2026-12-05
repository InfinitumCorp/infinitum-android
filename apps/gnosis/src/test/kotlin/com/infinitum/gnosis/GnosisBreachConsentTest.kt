package com.infinitum.gnosis

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GnosisBreachConsentTest {

    @Test
    fun defaultStoreRefusesBreachLookups() {
        assertFalse(MemoryBreachConsentStore().load())
    }

    @Test
    fun savedGrantIsLoadedBack() {
        val store = MemoryBreachConsentStore()
        store.save(true)
        assertTrue(store.load())
    }

    @Test
    fun revokingConsentIsLoadedBack() {
        val store = MemoryBreachConsentStore(initial = true)
        store.save(false)
        assertFalse(store.load())
    }

    @Test
    fun grantedConsentStillNeedsSignIn() {
        // A stored grant alone does not run a lookup: the sign-in gate still applies.
        assertFalse(GnosisRules.canRunBreachLookup(consentGranted = true, signedIn = false))
        assertTrue(GnosisRules.canRunBreachLookup(consentGranted = true, signedIn = true))
    }
}
