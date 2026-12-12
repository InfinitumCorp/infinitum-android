package com.infinitum.core.share

import com.infinitum.core.share.ShareIntentParser.ACTION_SEND
import com.infinitum.core.share.ShareIntentParser.ACTION_SEND_MULTIPLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentParserTest {

    @Test
    fun unknownActionIsNothing() {
        val result = ShareIntentParser.parse("android.intent.action.VIEW", "https://example.com")
        assertEquals(ShareKind.NOTHING, result.kind)
    }

    @Test
    fun nullActionIsNothing() {
        assertEquals(ShareKind.NOTHING, ShareIntentParser.parse(null, "hello").kind)
    }

    @Test
    fun emptyOrBlankTextWithoutStreamsIsNothing() {
        assertEquals(ShareKind.NOTHING, ShareIntentParser.parse(ACTION_SEND, null).kind)
        assertEquals(ShareKind.NOTHING, ShareIntentParser.parse(ACTION_SEND, "   \n\t ").kind)
    }

    @Test
    fun plainTextIsText() {
        val result = ShareIntentParser.parse(ACTION_SEND, "  Meeting at noon  ")
        assertEquals(ShareKind.TEXT, result.kind)
        assertEquals("Meeting at noon", result.text)
        assertNull(result.link)
    }

    @Test
    fun textWithHttpsLinkIsLink() {
        val result = ShareIntentParser.parse(ACTION_SEND, "Read this: https://infinitumcorporation.ai/news")
        assertEquals(ShareKind.LINK, result.kind)
        assertEquals("https://infinitumcorporation.ai/news", result.link)
    }

    @Test
    fun trailingSentencePunctuationIsStrippedFromLink() {
        val result = ShareIntentParser.parse(ACTION_SEND, "See (https://example.com/a).")
        assertEquals("https://example.com/a", result.link)
    }

    @Test
    fun httpLinkIsAccepted() {
        assertEquals("http://example.com", ShareIntentParser.firstSafeLink("go to http://example.com"))
    }

    @Test
    fun unsafeSchemesAreNeverReported() {
        assertNull(ShareIntentParser.firstSafeLink("javascript:alert(1)"))
        assertNull(ShareIntentParser.firstSafeLink("file:///data/data/secret"))
        assertNull(ShareIntentParser.firstSafeLink("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(ShareIntentParser.firstSafeLink("content://media/external/images/1"))
    }

    @Test
    fun firstSafeLinkIsUsedWhenAnUnsafeOneComesFirstInsideHttpText() {
        // The regex only matches http(s), so unsafe schemes are skipped and the safe one is kept.
        assertEquals(
            "https://example.com",
            ShareIntentParser.firstSafeLink("javascript:x https://example.com"),
        )
    }

    @Test
    fun hostlessOrMalformedUrlsAreRejected() {
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https:///path"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://.example.com"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://example.com."))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://exa mple.com"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://example.com/\u0007"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("ftp://example.com"))
    }

    @Test
    fun overlongLinkIsRejected() {
        val long = "https://example.com/" + "a".repeat(ShareIntentParser.MAX_LINK_CHARS)
        assertFalse(ShareIntentParser.isSafeHttpUrl(long))
    }

    @Test
    fun controlCharactersAreRemovedButNewlinesKept() {
        val text = ShareIntentParser.sanitizeText("line one\u0000\u0007\nline\ttwo")
        assertEquals("line one\nline\ttwo", text)
    }

    @Test
    fun textIsCappedAtMaximumLength() {
        val raw = "x".repeat(ShareIntentParser.MAX_TEXT_CHARS + 500)
        assertEquals(ShareIntentParser.MAX_TEXT_CHARS, ShareIntentParser.sanitizeText(raw).length)
    }

    @Test
    fun imageStreamsAreImage() {
        val result = ShareIntentParser.parse(
            ACTION_SEND_MULTIPLE,
            null,
            listOf("image/jpeg", "image/PNG"),
        )
        assertEquals(ShareKind.IMAGE, result.kind)
        assertEquals(2, result.itemCount)
        assertEquals(0, result.droppedItems)
    }

    @Test
    fun mixedOrUnknownStreamsAreFiles() {
        val result = ShareIntentParser.parse(ACTION_SEND, null, listOf("image/png", "application/pdf"))
        assertEquals(ShareKind.FILES, result.kind)
        assertEquals(2, result.itemCount)
    }

    @Test
    fun nullMimeTypeIsNotAnImage() {
        val result = ShareIntentParser.parse(ACTION_SEND, null, listOf(null))
        assertEquals(ShareKind.FILES, result.kind)
    }

    @Test
    fun streamsAreCappedAndDroppedCountIsReported() {
        val mimes = List(ShareIntentParser.MAX_ITEMS + 3) { "image/png" }
        val result = ShareIntentParser.parse(ACTION_SEND_MULTIPLE, null, mimes)
        assertEquals(ShareKind.IMAGE, result.kind)
        assertEquals(ShareIntentParser.MAX_ITEMS, result.itemCount)
        assertEquals(3, result.droppedItems)
    }

    @Test
    fun streamsWinOverTextAndKeepTheText() {
        val result = ShareIntentParser.parse(ACTION_SEND, "caption https://example.com", listOf("image/png"))
        assertEquals(ShareKind.IMAGE, result.kind)
        assertEquals("https://example.com", result.link)
        assertEquals("caption https://example.com", result.text)
    }

    @Test
    fun textIsNeverExecutedOrNavigatedByItself() {
        // A link is only a value. The parser never reports a javascript: link as a link.
        val result = ShareIntentParser.parse(ACTION_SEND, "javascript:alert(document.cookie)")
        assertEquals(ShareKind.TEXT, result.kind)
        assertTrue(result.link == null)
    }

    @Test
    fun capNeverSplitsASurrogatePair() {
        val raw = "a".repeat(ShareIntentParser.MAX_TEXT_CHARS - 1) + "😀" + "tail"
        val text = ShareIntentParser.sanitizeText(raw)
        assertEquals(ShareIntentParser.MAX_TEXT_CHARS - 1, text.length)
        assertFalse(text.last().isHighSurrogate())
    }

    @Test
    fun malformedHostOrPortIsRejected() {
        for (bad in listOf(
            "http://:80/x", "https://:", "http://host:abc", "http://host:99999999", "http://host:0",
            "http://a..b", "http://[", "http://-", "http://-a.com", "http://a-.com/x", "http://[]:80",
            "http://[zz::1]/", "http://example.com:/x", "https://user@example.com/",
        )) {
            assertFalse(bad, ShareIntentParser.isSafeHttpUrl(bad))
        }
        for (good in listOf(
            "https://example.com", "https://example.com:8443/x", "http://[::1]:8080/", "http://[2001:db8::1]",
            "https://sub-domain.example.co.uk/path?q=1#f", "http://localhost:65535",
        )) {
            assertTrue(good, ShareIntentParser.isSafeHttpUrl(good))
        }
    }

    @Test
    fun bidiControlsAreStrippedAndNeverInALink() {
        assertEquals("abc", ShareIntentParser.sanitizeText("a‮b⁦c⁩"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://example.com/‮gpj.exe"))
        assertFalse(ShareIntentParser.isSafeHttpUrl("https://exa​mple.com/"))
        // A zero-width joiner inside an emoji sequence is kept in plain text.
        val family = "👨‍👩"
        assertEquals(family, ShareIntentParser.sanitizeText(family))
    }

    @Test
    fun balancedClosingBracketStaysPartOfTheLink() {
        assertEquals(
            "https://en.wikipedia.org/wiki/Mercury_(planet)",
            ShareIntentParser.firstSafeLink("Read https://en.wikipedia.org/wiki/Mercury_(planet)"),
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Mercury_(planet)",
            ShareIntentParser.firstSafeLink("Read https://en.wikipedia.org/wiki/Mercury_(planet)."),
        )
        assertEquals(
            "https://example.com/a?q=[1]",
            ShareIntentParser.firstSafeLink("see https://example.com/a?q=[1]!"),
        )
    }

    @Test
    fun unmatchedClosingBracketsAroundALinkAreStripped() {
        assertEquals(
            "https://en.wikipedia.org/wiki/Mercury_(planet)",
            ShareIntentParser.firstSafeLink("(about https://en.wikipedia.org/wiki/Mercury_(planet))."),
        )
        assertEquals("https://example.com/a", ShareIntentParser.firstSafeLink("[https://example.com/a]"))
        assertEquals("https://example.com", ShareIntentParser.firstSafeLink("{https://example.com}),"))
    }
}
