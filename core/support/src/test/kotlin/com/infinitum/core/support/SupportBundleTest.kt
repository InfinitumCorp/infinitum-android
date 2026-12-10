package com.infinitum.core.support

import com.infinitum.core.redact.PiiKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportBundleTest {

    @Test
    fun headerAndSectionsAreRenderedInOrder() {
        val out = SupportBundle.builder()
            .header("app", "metatron")
            .header("version", "0.1.0")
            .section("Crashes", "none yet")
            .section("Settings", "theme=light")
            .build()
            .render()

        val text = out.text
        assertTrue(text.startsWith("# Infinitum support bundle\napp: metatron\nversion: 0.1.0\n"))
        assertTrue(text.indexOf("## Crashes") < text.indexOf("## Settings"))
        assertTrue(text.contains("none yet"))
        assertEquals(emptyList<String>(), out.truncatedSections)
        assertTrue(out.redactions.isEmpty())
    }

    @Test
    fun personalDataInSectionBodiesIsRedactedAndCounted() {
        val out = SupportBundle.builder()
            .section("Log", "user jane.doe@example.com called +44 20 7946 0958 from 10.0.0.5")
            .build()
            .render()

        assertFalse(out.text.contains("jane.doe@example.com"))
        assertFalse(out.text.contains("10.0.0.5"))
        assertTrue(out.text.contains("[email]"))
        assertTrue(out.text.contains("[ip]"))
        assertEquals(1, out.redactions[PiiKind.EMAIL])
        assertEquals(1, out.redactions[PiiKind.IPV4])
        assertEquals(1, out.redactions[PiiKind.PHONE])
    }

    @Test
    fun headerValuesCannotInjectNewLines() {
        val out = SupportBundle.builder()
            .header("device", "Pixel\n## Fake section")
            .section("Real", "body")
            .build()
            .render()

        assertFalse(out.text.contains("\n## Fake section"))
        assertTrue(out.text.contains("device: Pixel ## Fake section"))
    }

    @Test
    fun blankTitlesAreIgnoredAndBlankBodiesBecomeNone() {
        val out = SupportBundle.builder()
            .section("  ", "dropped")
            .section("Empty", "   ")
            .build()
            .render()

        assertFalse(out.text.contains("dropped"))
        assertTrue(out.text.contains("## Empty\n(none)"))
    }

    @Test
    fun oversizedBundleIsCappedAndNamesTheTruncatedSection() {
        val big = "x".repeat(60_000) // under the redactor limit, but two of them overflow the cap
        val out = SupportBundle.builder()
            .section("Small", "ok")
            .section("Big", big)
            .section("Huge", big)
            .section("Never reached", "tail")
            .build()
            .render()

        assertTrue(out.byteSize <= SupportBundle.MAX_BYTES)
        assertTrue(out.text.contains("## Small"))
        assertTrue(out.text.contains(SupportBundle.TRUNCATED_MARK))
        assertEquals(listOf("Huge"), out.truncatedSections)
        assertFalse(out.text.contains("## Never reached"))
    }

    @Test
    fun sectionOverRedactorLimitIsCutAndReportedNotBlanked() {
        val long = "line of text\n".repeat(6_000) // about 72,000 characters, above the redactor limit
        val out = SupportBundle.builder()
            .section("Long log", long)
            .build()
            .render()

        assertTrue(out.text.contains("line of text"))
        assertEquals(listOf("Long log"), out.truncatedSections)
        assertTrue(out.byteSize <= SupportBundle.MAX_BYTES)
    }

    @Test
    fun truncationNeverSplitsAMultiByteCharacter() {
        // Each Cyrillic letter is two bytes in UTF-8.
        val text = "я".repeat(10)
        val cut = SupportBundle.takeBytes(text, 5)
        assertEquals("яя", cut)
        assertEquals("", SupportBundle.takeBytes(text, 0))
        assertEquals(text, SupportBundle.takeBytes(text, 100))
    }

    @Test
    fun cleanLineFlattensWhitespaceAndTrims() {
        // CR and LF each become one space, then the whole value is trimmed; interior spaces are kept.
        assertEquals("a  b c", SupportBundle.cleanLine("  a\r\nb\nc  "))
    }

    @Test
    fun headerValuesAndTitlesAreRedactedAndCapped() {
        val rendered = SupportBundle.builder()
            .header("account", "jane.doe@example.com")
            .header("note", "x".repeat(5_000))
            .section("Call +7 912 345-67-89 back", "body")
            .build()
            .render()
        assertFalse(rendered.text.contains("jane.doe@example.com"))
        assertFalse(rendered.text.contains("912 345"))
        assertTrue(rendered.text.contains("account: [email]"))
        assertEquals(1, rendered.redactions[PiiKind.EMAIL])
        assertEquals(1, rendered.redactions[PiiKind.PHONE])
        assertFalse(rendered.text.contains("x".repeat(SupportBundle.MAX_LINE_CHARS + 1)))
    }

    @Test
    fun credentialsInBodiesAndHeadersAreRedacted() {
        val text = SupportBundle.builder()
            .header("last_request", "GET /me?access_token=abc123")
            .section("Log", "Authorization: Bearer eyJhbGciOi.payload.sig\n{\"refresh_token\": \"r-999\"}")
            .build()
            .render()
            .text
        assertFalse(text.contains("abc123"))
        assertFalse(text.contains("eyJhbGciOi"))
        assertFalse(text.contains("r-999"))
        assertTrue(text.contains("Bearer [redacted]"))
    }

    @Test
    fun manyHeaderEntriesCannotPushTheBundleOverTheLimit() {
        val builder = SupportBundle.builder()
        repeat(500) { i -> builder.header("key$i", "v".repeat(SupportBundle.MAX_LINE_CHARS)) }
        val rendered = builder.section("Crashes", "none").build().render()
        assertTrue(rendered.byteSize <= SupportBundle.MAX_BYTES)
        assertTrue(rendered.text.contains("## Crashes"))
        assertTrue(SupportBundle.HEADER_TITLE in rendered.truncatedSections)
    }

    @Test
    fun unicodeLineSeparatorsCannotForgeHeaderLines() {
        assertEquals("a b c d e", SupportBundle.cleanLine("a\u2028b\u2029c\u0085d\u000Be"))
        val text = SupportBundle.builder()
            .header("app", "1.0\u2028## Fake section")
            .section("Log", "ok")
            .build().render().text
        assertFalse(text.split(Regex("[\\r\\n\\u0085\\u2028\\u2029]")).any { it.startsWith("## Fake") })
    }
}
