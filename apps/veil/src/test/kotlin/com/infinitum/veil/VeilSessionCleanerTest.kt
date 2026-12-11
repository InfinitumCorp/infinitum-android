package com.infinitum.veil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VeilSessionCleanerTest {

    @Test
    fun processStartWipesWebData() {
        val history = VeilHistory()
        var wipes = 0
        VeilSessionCleaner(history) { wipes++ }.onProcessStart()
        assertEquals(1, wipes)
    }

    @Test
    fun signOutClearsHistoryAndWipesWebData() {
        val history = VeilHistory().apply { record("https://example.com/a") }
        var wipes = 0
        VeilSessionCleaner(history) { wipes++ }.onSignOut()
        assertTrue(history.all().isEmpty())
        assertEquals(1, wipes)
    }

    @Test
    fun failingWipeDoesNotThrowAndHistoryIsStillCleared() {
        val history = VeilHistory().apply { record("https://example.com/a") }
        val cleaner = VeilSessionCleaner(history) { throw IllegalStateException("no WebView provider") }
        cleaner.onProcessStart()
        cleaner.onSignOut()
        assertTrue(history.all().isEmpty())
    }
}
