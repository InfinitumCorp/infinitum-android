package com.infinitum.veil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VeilRulesTest {

    private fun opened(input: String): String {
        val d = VeilRules.decide(input)
        assertTrue("expected Open for '$input' but was $d", d is NavDecision.Open)
        return (d as NavDecision.Open).url
    }

    private fun refused(input: String): String {
        val d = VeilRules.decide(input)
        assertTrue("expected Refused for '$input' but was $d", d is NavDecision.Refused)
        return (d as NavDecision.Refused).reason
    }

    @Test
    fun emptyInputIsRefused() {
        assertEquals("Enter an address or a search.", refused("   "))
    }

    @Test
    fun bareHostBecomesHttpsUrl() {
        assertEquals("https://example.com/path", opened("example.com/path"))
    }

    @Test
    fun bareHostWithPortIsNotMistakenForAScheme() {
        assertEquals("https://example.com:8443/path", opened("example.com:8443/path"))
        assertEquals("https://example.com:8443", opened("example.com:8443"))
        assertEquals(
            "https://example.com:8443/redirect?u=http://x",
            opened("example.com:8443/redirect?u=http://x"),
        )
    }

    @Test
    fun internationalizedDomainOpensAsAnAddressNotASearch() {
        assertEquals("https://xn--e1afmkfd.xn--p1ai", opened("пример.рф"))
        assertEquals(
            "https://xn--e1afmkfd.xn--p1ai/path",
            opened("пример.рф/path"),
        )
        // A single Cyrillic word is still a search.
        assertTrue(opened("привет").startsWith(VeilRules.SEARCH_PREFIX))
    }

    @Test
    fun schemeLikeInputsStayRefused() {
        refused("javascript:alert(1)")
        refused("file:///etc/hosts")
        refused("intent://x.example#Intent;end")
        refused("data:text/html,hi")
    }

    @Test
    fun explicitHttpIsUpgradedToHttps() {
        assertEquals("https://example.com/", opened("http://example.com/"))
    }

    @Test
    fun httpsIsKeptAsIs() {
        assertEquals("https://example.org/a?b=1", opened("https://example.org/a?b=1"))
    }

    @Test
    fun dangerousSchemesAreRefused() {
        assertEquals("Veil opens only https pages.", refused("file:///etc/passwd"))
        assertEquals("Veil opens only https pages.", refused("javascript:alert(1)"))
        assertEquals("Veil opens only https pages.", refused("intent://scan#Intent;end"))
        assertEquals("Veil opens only https pages.", refused("content://com.android/x"))
    }

    @Test
    fun embeddedCredentialsAreRefused() {
        assertFalse(VeilRules.isAllowedNavigation("https://user:pass@example.com/"))
        assertEquals("That address is not allowed in Veil.", refused("https://user@example.com/"))
    }

    @Test
    fun wordsAndSpacesBecomeSearch() {
        val url = opened("tor browser guide")
        assertEquals("https://duckduckgo.com/?q=tor+browser+guide", url)
    }

    @Test
    fun singleWordWithoutDotIsSearch() {
        assertTrue(opened("localhost").startsWith(VeilRules.SEARCH_PREFIX))
    }

    @Test
    fun overlongInputIsRefused() {
        val long = "a".repeat(VeilRules.MAX_URL_LENGTH + 1)
        assertEquals("That input is too long.", refused(long))
    }

    @Test
    fun navigationCheckOnlyAllowsHttps() {
        assertTrue(VeilRules.isAllowedNavigation("https://example.com"))
        assertFalse(VeilRules.isAllowedNavigation("http://example.com"))
        assertFalse(VeilRules.isAllowedNavigation("intent://example.com"))
        assertFalse(VeilRules.isAllowedNavigation("https://"))
    }

    @Test
    fun navigationRefusesCredentialsWhateverTheSchemeCase() {
        assertFalse(VeilRules.isAllowedNavigation("HTTPS://user@evil.example"))
        assertFalse(VeilRules.isAllowedNavigation("Https://user:pw@evil.example/path"))
        assertTrue(VeilRules.isAllowedNavigation("HTTPS://example.com/path"))
    }

    @Test
    fun navigationRefusesWhitespaceAndControlCharacters() {
        assertFalse(VeilRules.isAllowedNavigation("https://exa mple.com"))
        assertFalse(VeilRules.isAllowedNavigation("https://example.com\n"))
        assertFalse(VeilRules.isAllowedNavigation("https://exa\tmple.com"))
        assertFalse(VeilRules.isAllowedNavigation("https://example.com/\u0000"))
    }

    @Test
    fun torIsNotClaimedAsActive() {
        assertFalse(VeilRules.torRoutingActive)
    }

    @Test
    fun historyKeepsNewestFirstAndCollapsesDuplicates() {
        val h = VeilHistory(limit = 3)
        h.record("https://a.example")
        h.record("https://a.example")
        h.record("https://b.example")
        assertEquals(listOf("https://b.example", "https://a.example"), h.all())
    }

    @Test
    fun historyIsBounded() {
        val h = VeilHistory(limit = 2)
        h.record("https://1.example")
        h.record("https://2.example")
        h.record("https://3.example")
        assertEquals(listOf("https://3.example", "https://2.example"), h.all())
    }

    @Test
    fun historyClears() {
        val h = VeilHistory()
        h.record("https://x.example")
        h.clear()
        assertTrue(h.all().isEmpty())
    }
}
