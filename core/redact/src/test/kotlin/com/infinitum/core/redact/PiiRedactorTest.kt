package com.infinitum.core.redact

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PiiRedactorTest {

    @Test
    fun blankInputIsReturnedUnchanged() {
        assertEquals(RedactionResult("   ", emptyMap()), PiiRedactor.redact("   "))
        assertEquals(RedactionResult("", emptyMap()), PiiRedactor.redact(""))
    }

    @Test
    fun plainTextWithNoPersonalDataIsUnchanged() {
        val input = "sync finished in 812 ms, 3 items, version 1.4.2"
        val result = PiiRedactor.redact(input)
        assertEquals(input, result.text)
        assertFalse(result.changed)
        assertEquals(0, result.total)
    }

    @Test
    fun emailAddressesAreRedacted() {
        val result = PiiRedactor.redact("sent to jane.doe+alerts@example.co.uk and bob@infinitumcorporation.ai")
        assertEquals("sent to [email] and [email]", result.text)
        assertEquals(2, result.counts[PiiKind.EMAIL])
    }

    @Test
    fun validLuhnCardNumbersAreRedacted() {
        // 4539 1488 0343 6467 passes Luhn; so does 4111111111111111 (a standard test number).
        val result = PiiRedactor.redact("charged 4539 1488 0343 6467 then 4111-1111-1111-1111")
        assertEquals("charged [card] then [card]", result.text)
        assertEquals(2, result.counts[PiiKind.CARD])
    }

    @Test
    fun digitRunsThatFailLuhnAreKept() {
        val input = "order 4539 1488 0343 6468 failed"
        val result = PiiRedactor.redact(input)
        assertEquals(input, result.text)
        assertEquals(null, result.counts[PiiKind.CARD])
    }

    @Test
    fun luhnHelperMatchesKnownValues() {
        assertTrue(PiiRedactor.luhnValid("79927398713"))
        assertFalse(PiiRedactor.luhnValid("79927398710"))
        assertFalse(PiiRedactor.luhnValid(""))
        assertFalse(PiiRedactor.luhnValid("12a4"))
    }

    @Test
    fun validIpv4AddressesAreRedacted() {
        val result = PiiRedactor.redact("connect from 192.168.1.20 to 10.0.0.1.")
        assertEquals("connect from [ip] to [ip].", result.text)
        assertEquals(2, result.counts[PiiKind.IPV4])
    }

    @Test
    fun invalidOctetsAreNotIpAddresses() {
        val input = "version 999.1.1.1 and 1.2.3"
        assertEquals(input, PiiRedactor.redact(input).text)
    }

    @Test
    fun internationalPhoneNumbersAreRedacted() {
        val result = PiiRedactor.redact("call +1 (202) 555-0147 or +44 20 7946 0958")
        assertEquals("call [phone] or [phone]", result.text)
        assertEquals(2, result.counts[PiiKind.PHONE])
    }

    @Test
    fun russianPhoneNumbersAreRedacted() {
        val result = PiiRedactor.redact("контакт 8 (495) 123-45-67")
        assertEquals("контакт [phone]", result.text)
        assertEquals(1, result.counts[PiiKind.PHONE])
    }

    @Test
    fun groupedUsPhoneNumbersAreRedacted() {
        val result = PiiRedactor.redact("office 202-555-0147 and (202) 555.0148")
        assertEquals("office [phone] and [phone]", result.text)
        assertEquals(2, result.counts[PiiKind.PHONE])
    }

    @Test
    fun bareShortDigitRunsAreKept() {
        val input = "retry 12345 after 2026 at code 9876543"
        assertEquals(input, PiiRedactor.redact(input).text)
    }

    @Test
    fun mixedTextKeepsSurroundingWords() {
        val result = PiiRedactor.redact("user bob@example.com from 203.0.113.7 paid 4111111111111111")
        assertEquals("user [email] from [ip] paid [card]", result.text)
        assertEquals(3, result.total)
        assertTrue(result.changed)
    }

    @Test
    fun redactionIsIdempotent() {
        val once = PiiRedactor.redact("a@b.io 203.0.113.7 +1 202 555 0147 4111111111111111")
        val twice = PiiRedactor.redact(once.text)
        assertEquals(once.text, twice.text)
        assertEquals(0, twice.total)
    }

    @Test
    fun oversizedInputIsRefusedNotPassedThrough() {
        val big = "x".repeat(PiiRedactor.MAX_INPUT_CHARS + 1) + " bob@example.com"
        val result = PiiRedactor.redact(big)
        assertEquals("", result.text)
        assertEquals(0, result.total)
    }

    @Test
    fun inputAtTheLimitIsScanned() {
        val pad = "x".repeat(PiiRedactor.MAX_INPUT_CHARS - 30)
        val result = PiiRedactor.redact("$pad bob@example.com")
        assertTrue(result.text.endsWith("[email]"))
    }

    @Test
    fun cardFollowedByMoreDigitsIsStillRedacted() {
        val r = PiiRedactor.redact("card 4111 1111 1111 1111 12/25")
        assertEquals("card [card] 12/25", r.text)
        assertEquals(1, r.counts[PiiKind.CARD])
        assertEquals("[card] 12", PiiRedactor.redact("4111111111111111 12").text)
    }

    @Test
    fun emailWithLongLocalPartIsRedacted() {
        assertEquals("to [email]", PiiRedactor.redact("to " + "a".repeat(70) + "@example.com").text)
    }

    @Test
    fun zeroPaddedIpv4IsRedactedButOutOfRangeIsNot() {
        assertEquals("host [ip]", PiiRedactor.redact("host 192.168.001.010").text)
        assertFalse(PiiRedactor.redact("v 999.1.1.1").changed)
    }
}
