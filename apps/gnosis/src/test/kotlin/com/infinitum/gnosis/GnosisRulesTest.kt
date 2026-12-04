package com.infinitum.gnosis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GnosisRulesTest {

    private fun finding(
        id: String,
        severity: Severity,
        status: FindingStatus = FindingStatus.Open,
        title: String = "Finding $id",
    ) = Finding(id, title, Area.Accounts, severity, status, "advice")

    @Test
    fun perfectScoreWhenNothingIsOpen() {
        val all = listOf(
            finding("a", Severity.Critical, FindingStatus.Resolved),
            finding("b", Severity.High, FindingStatus.Accepted),
        )
        assertEquals(100, GnosisRules.score(all))
        assertEquals(100, GnosisRules.score(emptyList()))
    }

    @Test
    fun scoreSubtractsOnlyOpenFindings() {
        val list = listOf(
            finding("a", Severity.High),            // open: -10
            finding("b", Severity.Medium, FindingStatus.InProgress), // open: -5
            finding("c", Severity.Critical, FindingStatus.Resolved), // closed: 0
        )
        assertEquals(85, GnosisRules.score(list))
    }

    @Test
    fun scoreIsClampedToZeroAndHundred() {
        val many = List(20) { finding("x$it", Severity.Critical) }
        assertEquals(0, GnosisRules.score(many))
    }

    @Test
    fun tierBandsUseFixedFloors() {
        assertEquals(ExposureTier.Strong, GnosisRules.tier(100))
        assertEquals(ExposureTier.Strong, GnosisRules.tier(80))
        assertEquals(ExposureTier.Fair, GnosisRules.tier(79))
        assertEquals(ExposureTier.Fair, GnosisRules.tier(50))
        assertEquals(ExposureTier.Exposed, GnosisRules.tier(49))
        assertEquals(ExposureTier.Exposed, GnosisRules.tier(0))
    }

    @Test
    fun openBySeverityKeepsZeroCountsAndHighestFirst() {
        val list = listOf(
            finding("a", Severity.High),
            finding("b", Severity.High, FindingStatus.Resolved),
            finding("c", Severity.Low),
        )
        val counts = GnosisRules.openBySeverity(list)
        assertEquals(listOf(Severity.Critical, Severity.High, Severity.Medium, Severity.Low), counts.map { it.first })
        assertEquals(listOf(0, 1, 0, 1), counts.map { it.second })
    }

    @Test
    fun openQueueSortsBySeverityThenTitle() {
        val list = listOf(
            finding("a", Severity.Low, title = "Zeta"),
            finding("b", Severity.High, title = "Beta"),
            finding("c", Severity.High, title = "Alpha"),
            finding("d", Severity.Critical, FindingStatus.Resolved, title = "Gone"),
        )
        assertEquals(listOf("Alpha", "Beta", "Zeta"), GnosisRules.openQueue(list).map { it.title })
    }

    @Test
    fun statusCyclesThroughStartResolveAndReopen() {
        assertEquals(FindingStatus.InProgress, GnosisRules.nextStatus(FindingStatus.Open))
        assertEquals(FindingStatus.Resolved, GnosisRules.nextStatus(FindingStatus.InProgress))
        assertEquals(FindingStatus.Open, GnosisRules.nextStatus(FindingStatus.Resolved))
        assertEquals(FindingStatus.Open, GnosisRules.nextStatus(FindingStatus.Accepted))
    }

    @Test
    fun actionLabelsMatchTheNextStep() {
        assertEquals("Start", GnosisRules.actionLabel(FindingStatus.Open))
        assertEquals("Mark resolved", GnosisRules.actionLabel(FindingStatus.InProgress))
        assertEquals("Reopen", GnosisRules.actionLabel(FindingStatus.Resolved))
        assertEquals("Reopen", GnosisRules.actionLabel(FindingStatus.Accepted))
    }

    @Test
    fun breachLookupNeedsConsentAndSignIn() {
        assertTrue(GnosisRules.canRunBreachLookup(consentGranted = true, signedIn = true))
        assertFalse(GnosisRules.canRunBreachLookup(consentGranted = false, signedIn = true))
        assertFalse(GnosisRules.canRunBreachLookup(consentGranted = true, signedIn = false))
        assertFalse(GnosisRules.canRunBreachLookup(consentGranted = false, signedIn = false))
    }

    @Test
    fun demoRepositoryChangesStatusOnly() {
        val repo = FakeGnosisRepository()
        val before = repo.findings.value.size
        repo.setStatus("f2", FindingStatus.Resolved)
        val updated = repo.findings.value.first { it.id == "f2" }
        assertEquals(FindingStatus.Resolved, updated.status)
        assertEquals(before, repo.findings.value.size)
    }
}
