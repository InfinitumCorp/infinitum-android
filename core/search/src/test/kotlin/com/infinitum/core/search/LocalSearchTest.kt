package com.infinitum.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {

    private val items = listOf(
        "Settings",
        "Wallet",
        "Cumulus Drive",
        "Cumulus Mail",
        "Ёлка заметки",
        "Wallet backup",
    )

    @Test
    fun normalizeTrimsLowercasesAndCollapsesSpaces() {
        assertEquals("cumulus drive", LocalSearch.normalize("   Cumulus   \t Drive  "))
    }

    @Test
    fun normalizeFoldsYoAndHandlesNull() {
        assertEquals("елка", LocalSearch.normalize("Ёлка"))
        assertEquals("", LocalSearch.normalize(null))
        assertEquals("", LocalSearch.normalize(""))
    }

    @Test
    fun normalizeCutsOverlongText() {
        val long = "a".repeat(LocalSearch.MAX_TEXT_LENGTH + 100)
        assertEquals(LocalSearch.MAX_TEXT_LENGTH, LocalSearch.normalize(long).length)
    }

    @Test
    fun emptyQueryReturnsFirstItemsUnchanged() {
        assertEquals(items, LocalSearch.rank("   ", items) { it })
        assertEquals(items.take(2), LocalSearch.rank("", items, limit = 2) { it })
    }

    @Test
    fun zeroOrNegativeLimitReturnsNothing() {
        assertEquals(emptyList<String>(), LocalSearch.rank("wallet", items, limit = 0) { it })
        assertEquals(emptyList<String>(), LocalSearch.rank("", items, limit = -1) { it })
    }

    @Test
    fun wordPrefixOutranksSubstring() {
        // "Email" comes first in the input, but "mail" starts a word in "Mailbox" and only sits inside "Email".
        val ranked = LocalSearch.rank("mail", listOf("Email", "Mailbox")) { it }
        assertEquals(listOf("Mailbox", "Email"), ranked)
    }

    @Test
    fun matchIsCaseInsensitiveAndIgnoresDiacriticsForYo() {
        assertEquals(listOf("Ёлка заметки"), LocalSearch.rank("ЕЛКА", items) { it })
    }

    @Test
    fun tokensAllMustMatch() {
        assertEquals(listOf("Cumulus Drive"), LocalSearch.rank("cumulus drive", items) { it })
        assertTrue(LocalSearch.rank("cumulus wallet", items) { it }.isEmpty())
    }

    @Test
    fun subsequenceMatchesTypos() {
        // "stg" is an in-order subsequence of "settings".
        assertEquals(listOf("Settings"), LocalSearch.rank("stg", items) { it })
    }

    @Test
    fun exactMatchRanksFirst() {
        val ranked = LocalSearch.rank("wallet", items) { it }
        assertEquals("Wallet", ranked[0])
        assertEquals("Wallet backup", ranked[1])
    }

    @Test
    fun tiesKeepOriginalOrder() {
        val input = listOf("beta one", "alpha one", "gamma one")
        assertEquals(input, LocalSearch.rank("one", input) { it })
    }

    @Test
    fun limitIsApplied() {
        val many = (1..100).map { "note $it" }
        assertEquals(5, LocalSearch.rank("note", many, limit = 5) { it }.size)
    }

    @Test
    fun rankUsesTextSelectorOnObjects() {
        data class Cmd(val id: String, val title: String)
        val cmds = listOf(Cmd("a", "Open wallet"), Cmd("b", "Sign out"))
        val ranked = LocalSearch.rank("sign", cmds) { it.title }
        assertEquals(listOf(Cmd("b", "Sign out")), ranked)
    }

    @Test
    fun scoreReturnsNullForNoMatchAndZeroForEmptyQuery() {
        assertNull(LocalSearch.score("zzz", "Settings"))
        assertEquals(0, LocalSearch.score("", "Settings"))
    }

    @Test
    fun emptyCandidateNeverMatchesNonEmptyQuery() {
        assertNull(LocalSearch.score("a", ""))
        assertNull(LocalSearch.score("a", null))
    }

    @Test
    fun queryIsCappedAtMaxTokens() {
        val query = (1..20).joinToString(" ") { "x$it" }
        assertEquals(LocalSearch.MAX_TOKENS, LocalSearch.tokens(query).size)
    }

    @Test
    fun overlongQueryIsCutNotScannedInFull() {
        val query = "a".repeat(LocalSearch.MAX_QUERY_LENGTH + 50)
        assertEquals(LocalSearch.MAX_QUERY_LENGTH, LocalSearch.normalize(query, LocalSearch.MAX_QUERY_LENGTH).length)
    }

    @Test
    fun nonMatchingItemsAreDroppedFromRanking() {
        assertEquals(emptyList<String>(), LocalSearch.rank("qqqq", items) { it })
    }

    @Test
    fun leadingWhitespaceDoesNotTurnAQueryIntoMatchAll() {
        val items = listOf("a", "b", "settings")
        assertEquals(listOf("settings"), LocalSearch.rank(" ".repeat(130) + "settings", items) { it })
        assertEquals("x", LocalSearch.normalize(" ".repeat(600) + "x"))
    }

    @Test
    fun noBreakAndOtherUnicodeSpacesSplitWords() {
        assertEquals("иван петров", LocalSearch.normalize("Иван Петров"))
        assertEquals("a b c", LocalSearch.normalize("a b　c"))
        val items = listOf("Иван Петров", "Пётр Сидоров")
        // "петров" is now a word-prefix match on the NBSP-separated name.
        assertEquals("Иван Петров", LocalSearch.rank("петров", items) { it }.first())
        assertEquals(listOf("Иван Петров"), LocalSearch.rank("иван петров", items) { it })
    }
}
