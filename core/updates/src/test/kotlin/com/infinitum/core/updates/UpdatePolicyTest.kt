package com.infinitum.core.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {

    private val manifest = UpdateManifest(
        latestVersion = "1.4.0",
        minSupportedVersion = "1.2.0",
        releaseNotes = "Offline cache, retry policy",
    )

    @Test
    fun `parses full, short and v-prefixed versions`() {
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse("1.2.3"))
        assertEquals(AppVersion(1, 2, 0), AppVersion.parse("1.2"))
        assertEquals(AppVersion(3, 0, 0), AppVersion.parse("3"))
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse("v1.2.3"))
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse("  V1.2.3  "))
    }

    @Test
    fun `refuses malformed versions`() {
        assertNull(AppVersion.parse(null))
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("v"))
        assertNull(AppVersion.parse("1.2.3-beta"))
        assertNull(AppVersion.parse("1.2.3+4"))
        assertNull(AppVersion.parse("1.2.3.4"))
        assertNull(AppVersion.parse("1..3"))
        assertNull(AppVersion.parse("-1.2.3"))
        assertNull(AppVersion.parse("1.2.x"))
        assertNull(AppVersion.parse("1234567.0.0"))
        assertNull(AppVersion.parse("1 .2.3"))
    }

    @Test
    fun `versions compare numerically not as text`() {
        assertTrue(AppVersion.parse("1.10.0")!! > AppVersion.parse("1.9.9")!!)
        assertTrue(AppVersion.parse("2.0.0")!! > AppVersion.parse("1.99.99")!!)
        assertEquals(0, AppVersion.parse("1.2")!!.compareTo(AppVersion.parse("1.2.0")!!))
    }

    @Test
    fun `current below minimum is mandatory`() {
        val d = UpdatePolicy.decide("1.1.9", manifest)
        assertEquals(UpdateKind.MANDATORY, d.kind)
        assertEquals("1.4.0", d.targetVersion.toString())
        assertEquals("Offline cache, retry policy", d.releaseNotes)
        assertTrue(d.isPromptable)
    }

    @Test
    fun `current between minimum and latest is optional`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        assertEquals(UpdateKind.OPTIONAL, d.kind)
        assertEquals("1.4.0", d.targetVersion.toString())
    }

    @Test
    fun `current at or above latest needs nothing and carries no notes`() {
        val atLatest = UpdatePolicy.decide("1.4.0", manifest)
        assertEquals(UpdateKind.NONE, atLatest.kind)
        assertEquals("", atLatest.releaseNotes)
        assertFalse(atLatest.isPromptable)
        assertEquals(UpdateKind.NONE, UpdatePolicy.decide("2.0.0", manifest).kind)
    }

    @Test
    fun `minimum above latest still sets a target and forces the update`() {
        val odd = UpdateManifest(latestVersion = "1.0.0", minSupportedVersion = "1.5.0", releaseNotes = "Security fix")
        val d = UpdatePolicy.decide("1.2.0", odd)
        assertEquals(UpdateKind.MANDATORY, d.kind)
        assertEquals("1.5.0", d.targetVersion.toString())
    }

    @Test
    fun `bad input never blocks the app`() {
        assertEquals(UpdateKind.NONE, UpdatePolicy.decide(null, manifest).kind)
        assertEquals(UpdateKind.NONE, UpdatePolicy.decide("1.0.0-beta", manifest).kind)
        assertEquals(UpdateKind.NONE, UpdatePolicy.decide("1.0.0", manifest.copy(latestVersion = "soon")).kind)
        assertEquals(UpdateKind.NONE, UpdatePolicy.decide("1.0.0", manifest.copy(minSupportedVersion = "")).kind)
        assertNull(UpdatePolicy.decide("1.0.0", manifest.copy(latestVersion = "soon")).targetVersion)
    }

    @Test
    fun `mandatory always prompts regardless of dismissal`() {
        val d = UpdatePolicy.decide("1.0.0", manifest)
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 1_000L, nowMillis = 1_001L))
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = null, nowMillis = 0L))
    }

    @Test
    fun `no update never prompts`() {
        val d = UpdatePolicy.decide("1.4.0", manifest)
        assertFalse(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = null, nowMillis = 1L))
    }

    @Test
    fun `optional prompts first time then stays quiet during snooze`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        val day = UpdatePolicy.DEFAULT_SNOOZE_MILLIS
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = null, nowMillis = 5L))
        assertFalse(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 0L, nowMillis = day - 1))
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 0L, nowMillis = day))
    }

    @Test
    fun `clock going backwards keeps optional prompt snoozed`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        assertFalse(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 10_000L, nowMillis = 5_000L))
    }

    @Test
    fun `custom snooze length is respected and negative is refused`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 0L, nowMillis = 100L, snoozeMillis = 100L))
        assertFalse(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 0L, nowMillis = 99L, snoozeMillis = 100L))
        try {
            UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 0L, nowMillis = 1L, snoozeMillis = -1L)
            throw AssertionError("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun `dismissal stamped far in the future does not hide the update for good`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        val day = UpdatePolicy.DEFAULT_SNOOZE_MILLIS
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = 10 * day, nowMillis = 0L))
        assertFalse(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = day - 1, nowMillis = 0L))
    }

    @Test
    fun `extreme timestamps do not overflow`() {
        val d = UpdatePolicy.decide("1.3.0", manifest)
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = Long.MIN_VALUE, nowMillis = Long.MAX_VALUE))
        assertTrue(UpdatePolicy.shouldPrompt(d, lastDismissedAtMillis = Long.MAX_VALUE, nowMillis = Long.MIN_VALUE))
    }
}
