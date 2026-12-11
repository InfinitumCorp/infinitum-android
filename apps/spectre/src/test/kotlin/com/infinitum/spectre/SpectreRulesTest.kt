package com.infinitum.spectre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectreRulesTest {

    private val sample = Lead("a", "Ana Lee", "Lee Works", "ana@example.com", Stage.New, 10_000)

    private fun input(
        name: String = "Ana Lee",
        company: String = "Lee Works",
        email: String = "new@example.com",
        value: String = "100",
    ) = NewLeadInput(name, company, email, value)

    @Test
    fun parsesDollarsToCents() {
        assertEquals(120_000L, SpectreRules.parseValueCents("1200"))
        assertEquals(120_050L, SpectreRules.parseValueCents("1200.5"))
        assertEquals(120_050L, SpectreRules.parseValueCents("1,200.50"))
        assertEquals(0L, SpectreRules.parseValueCents("0"))
    }

    @Test
    fun rejectsBadValues() {
        assertNull(SpectreRules.parseValueCents(""))
        assertNull(SpectreRules.parseValueCents("-5"))
        assertNull(SpectreRules.parseValueCents("1.234"))
        assertNull(SpectreRules.parseValueCents("abc"))
        assertNull(SpectreRules.parseValueCents("100000001"))
    }

    @Test
    fun formatsCents() {
        assertEquals("$1,200.50", SpectreRules.formatCents(120_050))
    }

    @Test
    fun emailMustBePlausible() {
        assertTrue(SpectreRules.isPlausibleEmail("a@b.co"))
        assertFalse(SpectreRules.isPlausibleEmail("no-at-sign"))
        assertFalse(SpectreRules.isPlausibleEmail("a b@c.com"))
        assertTrue(SpectreRules.isPlausibleEmail("first.last@mail.example.co.uk"))
        assertFalse(SpectreRules.isPlausibleEmail("a@b..c"))
        assertFalse(SpectreRules.isPlausibleEmail("a@.b.c"))
        assertFalse(SpectreRules.isPlausibleEmail("a@b.c."))
        assertFalse(SpectreRules.isPlausibleEmail("a@b.c\u0000x"))
    }

    @Test
    fun duplicateEmailIsCaseInsensitive() {
        assertTrue(SpectreRules.isDuplicateEmail(listOf(sample), "ANA@example.com"))
        assertFalse(SpectreRules.isDuplicateEmail(listOf(sample), "anna@example.com"))
        assertFalse(SpectreRules.isDuplicateEmail(listOf(sample), "ana@example.com", ignoreId = "a"))
    }

    @Test
    fun validNewLeadStartsInNew() {
        val check = SpectreRules.checkNewLead(input(), listOf(sample), newId = "n1")
        val ok = check as LeadCheck.Ok
        assertEquals(Stage.New, ok.draft.stage)
        assertEquals(10_000L, ok.draft.valueCents)
    }

    @Test
    fun blankNameCompanyAndDuplicateAreRefused() {
        assertTrue(SpectreRules.checkNewLead(input(name = "  "), emptyList(), "x") is LeadCheck.Invalid)
        assertTrue(SpectreRules.checkNewLead(input(company = ""), emptyList(), "x") is LeadCheck.Invalid)
        assertTrue(SpectreRules.checkNewLead(input(email = "ana@example.com"), listOf(sample), "x") is LeadCheck.Invalid)
    }

    @Test
    fun nextStageWalksOpenStagesOnly() {
        assertEquals(Stage.Contacted, SpectreRules.nextStage(Stage.New))
        assertEquals(Stage.Proposal, SpectreRules.nextStage(Stage.Qualified))
        // Proposal has no open successor; closing as Won is an explicit action.
        assertNull(SpectreRules.nextStage(Stage.Proposal))
        assertNull(SpectreRules.nextStage(Stage.Won))
        assertNull(SpectreRules.nextStage(Stage.Lost))
    }

    @Test
    fun sameStageMoveIsRefused() {
        val result = SpectreRules.move(sample, Stage.New)
        assertTrue(result is MoveResult.Refused)
    }

    @Test
    fun openLeadCanMoveOrClose() {
        val moved = SpectreRules.move(sample, Stage.Qualified) as MoveResult.Moved
        assertEquals(Stage.Qualified, moved.lead.stage)
        val lost = SpectreRules.move(sample, Stage.Lost) as MoveResult.Moved
        assertEquals(Stage.Lost, lost.lead.stage)
    }

    @Test
    fun closedLeadOnlyReopensToContacted() {
        val won = sample.copy(stage = Stage.Won)
        assertTrue(SpectreRules.move(won, Stage.Proposal) is MoveResult.Refused)
        val reopened = SpectreRules.move(won, Stage.Contacted) as MoveResult.Moved
        assertEquals(Stage.Contacted, reopened.lead.stage)
    }

    @Test
    fun pipelineTotalsIgnoreClosedDeals() {
        val leads = listOf(
            sample,
            sample.copy(id = "b", stage = Stage.Proposal, valueCents = 5_000),
            sample.copy(id = "c", stage = Stage.Won, valueCents = 99_000),
            sample.copy(id = "d", stage = Stage.Lost, valueCents = 77_000),
        )
        assertEquals(15_000L, SpectreRules.openPipelineCents(leads))
        assertEquals(99_000L, SpectreRules.wonCents(leads))
    }

    @Test
    fun winRateUsesClosedDealsOnly() {
        assertNull(SpectreRules.winRatePercent(listOf(sample)))
        val leads = listOf(
            sample,
            sample.copy(id = "b", stage = Stage.Won),
            sample.copy(id = "c", stage = Stage.Won),
            sample.copy(id = "d", stage = Stage.Lost),
        )
        assertEquals(67, SpectreRules.winRatePercent(leads))
        assertEquals(100, SpectreRules.winRatePercent(listOf(sample.copy(stage = Stage.Won))))
        assertEquals(0, SpectreRules.winRatePercent(listOf(sample.copy(stage = Stage.Lost))))
    }

    @Test
    fun blankQueryMatchesAndSearchIsCaseInsensitive() {
        assertTrue(SpectreRules.matchesQuery(sample, "  "))
        assertTrue(SpectreRules.matchesQuery(sample, "LEE WORKS"))
        assertTrue(SpectreRules.matchesQuery(sample, "ana@"))
        assertFalse(SpectreRules.matchesQuery(sample, "zebra"))
    }

    @Test
    fun displayOrderIsStageThenName() {
        val leads = listOf(
            sample.copy(id = "1", name = "Zed", stage = Stage.New),
            sample.copy(id = "2", name = "Amy", stage = Stage.Proposal),
            sample.copy(id = "3", name = "Bob", stage = Stage.New),
        )
        assertEquals(listOf("Bob", "Zed", "Amy"), SpectreRules.sortForDisplay(leads).map { it.name })
    }

    @Test
    fun stageCountsKeepsEveryStageInPipelineOrder() {
        val leads = listOf(
            sample.copy(id = "1", stage = Stage.New),
            sample.copy(id = "2", stage = Stage.New),
            sample.copy(id = "3", stage = Stage.Won),
        )
        val counts = SpectreRules.stageCounts(leads)
        assertEquals(Stage.entries, counts.keys.toList())
        assertEquals(2, counts[Stage.New])
        assertEquals(0, counts[Stage.Qualified])
        assertEquals(1, counts[Stage.Won])
    }

    @Test
    fun stageCountsOfNoLeadsIsAllZero() {
        val counts = SpectreRules.stageCounts(emptyList())
        assertEquals(Stage.entries.size, counts.size)
        assertTrue(counts.values.all { it == 0 })
    }

    @Test
    fun openLeadCountExcludesWonAndLost() {
        val leads = listOf(
            sample.copy(id = "1", stage = Stage.Contacted),
            sample.copy(id = "2", stage = Stage.Proposal),
            sample.copy(id = "3", stage = Stage.Won),
            sample.copy(id = "4", stage = Stage.Lost),
        )
        assertEquals(2, SpectreRules.openLeadCount(leads))
        assertEquals(0, SpectreRules.openLeadCount(emptyList()))
    }

    @Test
    fun misplacedCommasAreRefusedNotGuessed() {
        assertNull(SpectreRules.parseValueCents("1,20"))
        assertNull(SpectreRules.parseValueCents("1,2,3,4"))
        assertNull(SpectreRules.parseValueCents(",,5"))
        assertNull(SpectreRules.parseValueCents("12,34,5.00"))
        assertNull(SpectreRules.parseValueCents("1,200."))
        assertEquals(123_456_700L, SpectreRules.parseValueCents("1,234,567"))
        assertEquals(99_900L, SpectreRules.parseValueCents(" 999 "))
    }

    @Test
    fun emailWithUnicodeSpaceOrInvisibleFormatCharIsRefused() {
        assertFalse(SpectreRules.isPlausibleEmail("maya\u00A0okafor@example.com"))
        assertFalse(SpectreRules.isPlausibleEmail("maya@exa\u2003mple.com"))
        assertFalse(SpectreRules.isPlausibleEmail("maya\u202E@example.com"))
        assertFalse(SpectreRules.isPlausibleEmail("ma\u200Bya@example.com"))
        // A zero-width space must not let a second lead share a visible address with the first.
        val existing = listOf(Lead("d1", "Maya", "Harbor", "maya@example.com", Stage.New, 0))
        val check = SpectreRules.checkNewLead(
            NewLeadInput("Maya", "Harbor", "ma\u200Bya@example.com", "10"),
            existing,
            "n1",
        )
        assertTrue(check is LeadCheck.Invalid)
        assertTrue(SpectreRules.isPlausibleEmail("  maya@example.com  "))
    }
}
