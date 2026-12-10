package com.infinitum.core.shortcuts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutPlannerTest {

    private val scheme = "com.infinitum.scalvs"

    private fun sc(
        id: String = "agents",
        short: String = "Agents",
        long: String = "Open agents",
        link: String = "$scheme://agents",
        rank: Int = 0,
    ) = AppShortcut(id, short, long, link, rank)

    @Test
    fun keepsValidShortcutUnchanged() {
        val out = ShortcutPlanner.plan(listOf(sc()), scheme)
        assertEquals(listOf(sc()), out)
    }

    @Test
    fun invalidAppSchemeReturnsNothing() {
        assertTrue(ShortcutPlanner.plan(listOf(sc()), "Bad Scheme").isEmpty())
        assertTrue(ShortcutPlanner.plan(listOf(sc()), "").isEmpty())
        assertTrue(ShortcutPlanner.plan(listOf(sc()), "1abc").isEmpty())
    }

    @Test
    fun capsAtMaxShortcutsOrderedByRankThenInput() {
        val list = (1..6).map { sc(id = "s$it", link = "$scheme://s$it", rank = if (it == 5) 9 else 0) }
        val out = ShortcutPlanner.plan(list, scheme)
        assertEquals(ShortcutPlanner.MAX_SHORTCUTS, out.size)
        assertEquals("s5", out.first().id)
        assertEquals(listOf("s5", "s1", "s2", "s3"), out.map { it.id })
    }

    @Test
    fun duplicateIdsKeepFirstOccurrence() {
        val out = ShortcutPlanner.plan(
            listOf(sc(id = "a", long = "First"), sc(id = "a", long = "Second")),
            scheme,
        )
        assertEquals(1, out.size)
        assertEquals("First", out.single().longLabel)
    }

    @Test
    fun badIdsAreDropped() {
        val bad = listOf("", "Upper", "1start", "has space", "x".repeat(65), "bad/slash")
        val out = ShortcutPlanner.plan(bad.map { sc(id = it) }, scheme)
        assertTrue(out.isEmpty())
    }

    @Test
    fun idIsTrimmedBeforeCheck() {
        val out = ShortcutPlanner.plan(listOf(sc(id = "  agents  ")), scheme)
        assertEquals("agents", out.single().id)
    }

    @Test
    fun blankLabelsAreDropped() {
        assertTrue(ShortcutPlanner.plan(listOf(sc(short = "   ")), scheme).isEmpty())
        assertTrue(ShortcutPlanner.plan(listOf(sc(long = "\t\n")), scheme).isEmpty())
    }

    @Test
    fun labelsAreCleanedAndCapped() {
        val out = ShortcutPlanner.plan(
            listOf(sc(short = "  Very   long\u0000short label  ", long = "x".repeat(40))),
            scheme,
        ).single()
        assertEquals("Very long", out.shortLabel)
        assertEquals(ShortcutPlanner.MAX_LONG_LABEL, out.longLabel.length)
    }

    @Test
    fun foreignSchemesAreRejected() {
        val links = listOf(
            "https://evil.example/agents",
            "javascript:alert(1)",
            "file:///sdcard/x",
            "content://com.other/x",
            "intent://x#Intent;end",
            "com.other.app://agents",
        )
        assertTrue(ShortcutPlanner.plan(links.map { sc(link = it) }, scheme).isEmpty())
    }

    @Test
    fun deepLinkWithoutPathIsRejected() {
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://", scheme))
        assertTrue(ShortcutPlanner.plan(listOf(sc(link = "$scheme://")), scheme).isEmpty())
    }

    @Test
    fun deepLinkWithWhitespaceOrControlCharsIsRejected() {
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a b", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a\u0001b", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a\u007fb", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a\u0085b", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a b", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://a‮b", scheme))
    }

    @Test
    fun deepLinkWithOnlySlashesQueryOrFragmentIsRejected() {
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme:///", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://?x=1", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("$scheme://#top", scheme))
        assertTrue(ShortcutPlanner.isSafeDeepLink("$scheme://agents?tab=1", scheme))
        assertTrue(ShortcutPlanner.isSafeDeepLink("$scheme:///agents", scheme))
    }

    @Test
    fun schemeMatchIsCaseInsensitiveButStillOwnApp() {
        assertTrue(ShortcutPlanner.isSafeDeepLink("COM.INFINITUM.SCALVS://agents", scheme))
        assertFalse(ShortcutPlanner.isSafeDeepLink("com.infinitum.scalvsx://agents", scheme))
    }

    @Test
    fun badEntriesDoNotRemoveGoodOnes() {
        val out = ShortcutPlanner.plan(
            listOf(
                sc(id = "bad", link = "https://x.example"),
                sc(id = "good", link = "$scheme://good"),
            ),
            scheme,
        )
        assertEquals(listOf("good"), out.map { it.id })
    }

    @Test
    fun cleanLabelReturnsNullForBlankAndTrimsAfterCut() {
        assertNull(ShortcutPlanner.cleanLabel("   ", 10))
        assertEquals("abcdefghi", ShortcutPlanner.cleanLabel("abcdefghi jk", 10))
    }

    @Test
    fun emptyInputGivesEmptyOutput() {
        assertTrue(ShortcutPlanner.plan(emptyList(), scheme).isEmpty())
    }

    @Test
    fun labelCapNeverSplitsASurrogatePair() {
        val label = ShortcutPlanner.cleanLabel("abcdefghi😀", ShortcutPlanner.MAX_SHORT_LABEL)
        assertEquals("abcdefghi", label)
    }

    @Test
    fun cleanLabelDropsBidiAndZeroWidthAndTreatsC1AsSpace() {
        assertEquals("Inbox", ShortcutPlanner.cleanLabel("\u202EIn\u200Bbox\u2066", 10))
        assertEquals("New note", ShortcutPlanner.cleanLabel("New\u0085note", 10))
    }
}
