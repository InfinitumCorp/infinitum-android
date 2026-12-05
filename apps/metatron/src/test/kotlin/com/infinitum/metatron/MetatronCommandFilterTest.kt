package com.infinitum.metatron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetatronCommandFilterTest {

    private val commands = MetatronRules.demoCommands

    @Test
    fun blankQueryReturnsEveryCommand() {
        assertEquals(commands, MetatronRules.filterCommands(commands, "   "))
    }

    @Test
    fun matchIsCaseInsensitiveAndFindsTitleWords() {
        val result = MetatronRules.filterCommands(commands, "SYNC")
        assertEquals(listOf("sync"), result.map { it.id })
    }

    @Test
    fun matchesSubtitleText() {
        val result = MetatronRules.filterCommands(commands, "encrypted")
        assertEquals(listOf("backup"), result.map { it.id })
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf("prices"), MetatronRules.filterCommands(commands, "price token").map { it.id })
        assertTrue(MetatronRules.filterCommands(commands, "sync token").isEmpty())
    }

    @Test
    fun unknownQueryReturnsEmptyList() {
        assertTrue(MetatronRules.filterCommands(commands, "zzz-no-such-command").isEmpty())
    }

    @Test
    fun filterDoesNotChangeRunningState() {
        val result = MetatronRules.filterCommands(commands, "digest")
        assertEquals(commands.first { it.id == "digest" }, result.single())
    }
}
