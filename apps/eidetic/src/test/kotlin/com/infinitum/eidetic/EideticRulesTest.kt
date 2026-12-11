package com.infinitum.eidetic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EideticRulesTest {

    private val allOn = ConsentScope.entries.associateWith { true }

    @Test
    fun undecidedUntilEveryScopeHasAnAnswer() {
        assertFalse(EideticRules.isDecided(emptyMap()))
        assertFalse(EideticRules.isDecided(mapOf(ConsentScope.Camera to false)))
        assertTrue(EideticRules.isDecided(allOn))
    }

    @Test
    fun scopesAreOffUnlessExplicitlyAllowed() {
        val none = emptyMap<ConsentScope, Boolean>()
        ConsentScope.entries.forEach { assertFalse(EideticRules.isAllowed(it, none)) }
        assertFalse(EideticRules.isAllowed(ConsentScope.Camera, mapOf(ConsentScope.Camera to false)))
    }

    @Test
    fun toolWithoutScopeRunsWithNoConsent() {
        assertTrue(EideticRules.canRun(IdentityTool.ProfileSummary, emptyMap()))
        assertNull(EideticRules.blockingScope(IdentityTool.ProfileSummary, emptyMap()))
    }

    @Test
    fun toolIsBlockedUntilItsOwnScopeIsAllowed() {
        val cameraOnly = mapOf(ConsentScope.Camera to true)
        assertTrue(EideticRules.canRun(IdentityTool.FaceCheck, cameraOnly))
        assertFalse(EideticRules.canRun(IdentityTool.ContactMatch, cameraOnly))
        assertEquals(ConsentScope.Contacts, EideticRules.blockingScope(IdentityTool.ContactMatch, cameraOnly))
        assertEquals(
            ConsentScope.IdentityDocuments,
            EideticRules.blockingScope(IdentityTool.DocumentChecklist, emptyMap()),
        )
    }

    @Test
    fun withAnswerChangesOnlyOneScope() {
        val start = mapOf(ConsentScope.Camera to true, ConsentScope.Location to true)
        val next = EideticRules.withAnswer(start, ConsentScope.Camera, false)
        assertEquals(false, next[ConsentScope.Camera])
        assertEquals(true, next[ConsentScope.Location])
    }

    @Test
    fun draftBecomesFullAnswerSetWithUnsetScopesRefused() {
        val answers = EideticRules.fromDraft(mapOf(ConsentScope.Contacts to true))
        assertTrue(EideticRules.isDecided(answers))
        assertEquals(listOf(ConsentScope.Contacts), EideticRules.allowedScopes(answers))
    }

    @Test
    fun revokeAllRefusesEveryScopeAndStaysDecided() {
        val revoked = EideticRules.revokeAll()
        assertTrue(EideticRules.isDecided(revoked))
        assertTrue(EideticRules.allowedScopes(revoked).isEmpty())
    }

    @Test
    fun maskEmailKeepsFirstLetterAndDomain() {
        assertEquals("j***@example.com", EideticRules.maskEmail("jane@example.com"))
        assertEquals("", EideticRules.maskEmail("  "))
        assertEquals("", EideticRules.maskEmail(null))
        assertEquals("***", EideticRules.maskEmail("noatsign"))
    }

    @Test
    fun maskEmailHidesEveryPartOfTheLocalPart() {
        assertEquals("\"***@example.com", EideticRules.maskEmail("\"john@doe\"@example.com"))
        assertEquals("a***@c.org", EideticRules.maskEmail("a@b@c.org"))
        assertEquals("\uD83D\uDE00***@example.com", EideticRules.maskEmail("\uD83D\uDE00x@example.com"))
    }

    @Test
    fun maskTailKeepsOnlyLastFourCharacters() {
        assertEquals("****0123", EideticRules.maskTail("+15550100123"))
        assertEquals("****", EideticRules.maskTail("abc"))
    }

    @Test
    fun maskTailNeverRevealsMostOfAShortValue() {
        assertEquals("****4", EideticRules.maskTail("X1234"))
        assertEquals("****56", EideticRules.maskTail("123456"))
        assertEquals("****678", EideticRules.maskTail("AB12345678"))
        assertEquals("****5678", EideticRules.maskTail("ABCD12345678"))
    }
}
