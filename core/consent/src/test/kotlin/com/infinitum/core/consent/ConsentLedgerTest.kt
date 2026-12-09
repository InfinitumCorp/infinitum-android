package com.infinitum.core.consent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConsentLedgerTest {

    @Test
    fun emptyLedgerWithholdsEveryScope() {
        val ledger = ConsentLedger.empty()
        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("camera.capture"))
        assertFalse(ledger.isGranted("camera.capture"))
        assertTrue(ledger.history().isEmpty())
        assertTrue(ledger.scopes().isEmpty())
    }

    @Test
    fun grantThenWithdrawKeepsBothEvents() {
        val ledger = ConsentLedger.empty()
            .grant("contacts", 1_000L, "v1")
            .withdraw("contacts", 2_000L, "v1")

        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("contacts"))
        assertFalse(ledger.isGranted("contacts"))
        assertEquals(2, ledger.history("contacts").size)
        assertEquals(ConsentStatus.GRANTED, ledger.history("contacts")[0].status)
    }

    @Test
    fun grantIsReturnedAsNewLedgerAndOldLedgerIsUnchanged() {
        val before = ConsentLedger.empty()
        val after = before.grant("location", 5L, "v1")

        assertFalse(before.isGranted("location"))
        assertTrue(after.isGranted("location"))
    }

    @Test
    fun grantRequiresMatchingPolicyVersion() {
        val ledger = ConsentLedger.empty().grant("identity.face", 10L, "2026-12-01")

        assertTrue(ledger.isGranted("identity.face", "2026-12-01"))
        assertFalse(ledger.isGranted("identity.face", "2026-12-15"))
        assertTrue(ledger.isGranted("identity.face"))
    }

    @Test
    fun newerPolicyVersionNeedsFreshConsent() {
        val ledger = ConsentLedger.empty()
            .grant("gnosis.breach", 1L, "v1")
            .grant("gnosis.breach", 2L, "v2")

        assertTrue(ledger.isGranted("gnosis.breach", "v2"))
        assertFalse(ledger.isGranted("gnosis.breach", "v1"))
    }

    @Test
    fun scopesAreIsolated() {
        val ledger = ConsentLedger.empty()
            .grant("a.one", 1L, "v1")
            .withdraw("a.two", 1L, "v1")

        assertTrue(ledger.isGranted("a.one"))
        assertFalse(ledger.isGranted("a.two"))
        assertEquals(listOf("a.one", "a.two"), ledger.scopes())
        assertEquals(1, ledger.history("a.one").size)
    }

    @Test
    fun outOfOrderGrantIsRefused() {
        val ledger = ConsentLedger.empty().withdraw("mail.sync", 100L, "v1")
        try {
            ledger.grant("mail.sync", 99L, "v1")
            fail("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("earlier"))
        }
    }

    @Test
    fun withdrawalAfterClockMovedBackStillWithdraws() {
        val ledger = ConsentLedger.empty().grant("mail.sync", 100L, "v1").grant("other", 500L, "v1")
        val withdrawn = ledger.withdraw("mail.sync", 99L, "v1")
        assertEquals(ConsentStatus.WITHDRAWN, withdrawn.status("mail.sync"))
        assertEquals(100L, withdrawn.history("mail.sync").last().atMillis)
        val all = ledger.withdrawAll(10L, "v1")
        assertFalse(all.isGranted("mail.sync"))
        assertFalse(all.isGranted("other"))
        // Still round-trips: the clamped time is not out of order.
        assertEquals(all.serialize(), ConsentLedger.parse(all.serialize()).serialize())
    }

    @Test
    fun versionWithUnicodeSpaceIsInvalid() {
        assertFalse(ConsentLedger.isValidVersion("v1\u3000"))
        assertFalse(ConsentLedger.isValidVersion("v1\u00A0"))
        assertFalse(ConsentLedger.isValidVersion("v1\u2028"))
        assertFalse(ConsentLedger.isValidVersion("v1\u0085"))
        assertTrue(ConsentLedger.isValidVersion("2026-12.v1"))
    }

    @Test
    fun sameTimestampIsAllowed() {
        val ledger = ConsentLedger.empty()
            .grant("mail.sync", 100L, "v1")
            .withdraw("mail.sync", 100L, "v1")
        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("mail.sync"))
    }

    @Test
    fun invalidScopeIsRefused() {
        listOf("", "Camera", "1camera", "cam era", "cam|era", "x".repeat(65)).forEach { bad ->
            try {
                ConsentLedger.empty().grant(bad, 1L, "v1")
                fail("scope should be refused: $bad")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun invalidVersionOrTimeIsRefused() {
        val ledger = ConsentLedger.empty()
        listOf("", "v 1", "v|1", "x".repeat(33), "v\n1").forEach { bad ->
            try {
                ledger.grant("contacts", 1L, bad)
                fail("version should be refused: [$bad]")
            } catch (expected: IllegalArgumentException) {
                // expected
            }
        }
        try {
            ledger.grant("contacts", -1L, "v1")
            fail("negative time should be refused")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun withdrawAllOnlyTouchesGrantedScopes() {
        val ledger = ConsentLedger.empty()
            .grant("camera", 1L, "v1")
            .grant("contacts", 2L, "v1")
            .withdraw("contacts", 3L, "v1")
            .withdrawAll(4L, "v1")

        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("camera"))
        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("contacts"))
        // camera gained one withdraw event; contacts was already withdrawn, so no new event.
        assertEquals(2, ledger.history("camera").size)
        assertEquals(2, ledger.history("contacts").size)
    }

    @Test
    fun serializeRoundTrips() {
        val ledger = ConsentLedger.empty()
            .grant("identity.face", 1_700L, "v1")
            .withdraw("identity.face", 1_800L, "v1")
            .grant("location", 1_900L, "2026-12-04")

        val restored = ConsentLedger.parse(ledger.serialize())

        assertEquals(ledger.serialize(), restored.serialize())
        assertEquals(ConsentStatus.GRANTED, restored.status("location"))
        assertEquals(ConsentStatus.WITHDRAWN, restored.status("identity.face"))
        assertEquals(3, restored.history().size)
    }

    @Test
    fun parseSkipsMalformedLines() {
        val text = """
            camera|GRANTED|10|v1
            garbage line
            contacts|MAYBE|10|v1
            Bad Scope|GRANTED|10|v1
            location|GRANTED|notanumber|v1
            location|GRANTED|-5|v1
            too|many|fields|here|x
            mail|GRANTED|20|v1

        """.trimIndent()

        val ledger = ConsentLedger.parse(text)
        assertEquals(listOf("camera", "mail"), ledger.scopes())
        assertTrue(ledger.isGranted("camera"))
        assertTrue(ledger.isGranted("mail"))
        assertFalse(ledger.isGranted("contacts"))
    }

    @Test
    fun parseNeverGrantsFromMalformedInput() {
        val ledger = ConsentLedger.parse("contacts|granted|10|v1\ncontacts|GRANTED||v1")
        assertEquals(ConsentStatus.WITHDRAWN, ledger.status("contacts"))
        assertFalse(ledger.isGranted("contacts"))
    }

    @Test
    fun parseOutOfOrderLineForAGrantedScopeFailsClosed() {
        val text = "mail|GRANTED|50|v1\nmail|WITHDRAWN|40|v1\nnews|WITHDRAWN|50|v1\nnews|GRANTED|40|v1"
        val ledger = ConsentLedger.parse(text)
        // The damaged withdrawal is not dropped: the granted scope is withdrawn at its last time.
        assertEquals(2, ledger.history("mail").size)
        assertFalse(ledger.isGranted("mail"))
        assertEquals(50L, ledger.history("mail").last().atMillis)
        // An out-of-order grant is still skipped and grants nothing.
        assertEquals(1, ledger.history("news").size)
        assertFalse(ledger.isGranted("news"))
    }

    @Test
    fun truncatedWithdrawalLineDoesNotLeaveConsentOn() {
        listOf("a.b|WITHDRAWN|2000", "a.b|WITHDRAWN|20", "a.b|WITHDR", "a.b|WITHDRAWN|2000|v 1").forEach { tail ->
            val ledger = ConsentLedger.parse("a.b|GRANTED|1000|v1\n$tail")
            assertFalse("tail [$tail]", ledger.isGranted("a.b"))
            assertEquals(ConsentStatus.WITHDRAWN, ledger.status("a.b"))
            // Round-trips to a clean ledger that stays withdrawn.
            assertFalse(ConsentLedger.parse(ledger.serialize()).isGranted("a.b"))
        }
    }

    @Test
    fun withdrawNeverFailsForAGrantedScope() {
        val ledger = ConsentLedger.empty().grant("mail", 100L, "v1")
        val negative = ledger.withdraw("mail", -1L, "v1")
        assertFalse(negative.isGranted("mail"))
        assertEquals(100L, negative.history("mail").last().atMillis)
        val badVersion = ledger.withdraw("mail", 200L, "bad version")
        assertFalse(badVersion.isGranted("mail"))
        assertEquals("v1", badVersion.history("mail").last().policyVersion)
        val all = ConsentLedger.empty().grant("a", 1L, "v1").grant("b", 2L, "v1").withdrawAll(-5L, "")
        assertFalse(all.isGranted("a"))
        assertFalse(all.isGranted("b"))
    }

    @Test
    fun blankTextParsesToEmptyLedger() {
        assertEquals("", ConsentLedger.parse("  \n \n").serialize())
        assertNull(ConsentLedger.parse("").history().firstOrNull())
    }

    @Test
    fun scopeAndVersionValidators() {
        assertTrue(ConsentLedger.isValidScope("hrvst.capture"))
        assertTrue(ConsentLedger.isValidScope("a"))
        assertFalse(ConsentLedger.isValidScope("hrvst-capture"))
        assertTrue(ConsentLedger.isValidVersion("2026-12-04"))
        assertFalse(ConsentLedger.isValidVersion("has space"))
    }
}
