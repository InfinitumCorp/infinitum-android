package com.infinitum.metatron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetatronRulesTest {

    private val commands = MetatronRules.demoCommands

    @Test
    fun demoCommandIdsAreUnique() {
        assertEquals(commands.size, commands.map { it.id }.toSet().size)
    }

    @Test
    fun demoCommandsHaveTitlesAndSubtitles() {
        commands.forEach {
            assertTrue(it.id, it.title.isNotBlank())
            assertTrue(it.id, it.subtitle.isNotBlank())
        }
    }

    @Test
    fun demoCatalogContainsNoMilitaryOrDefenseTerms() {
        val banned = listOf("aether", "odin", "daemon", "eon", "argus", "defense", "military")
        commands.forEach { command ->
            val text = "${command.id} ${command.title} ${command.subtitle}".lowercase()
            banned.forEach { word -> assertFalse("${command.id} mentions $word", text.contains(word)) }
        }
    }

    @Test
    fun toggleFlipsOnlyTheTargetCommand() {
        val updated = MetatronRules.toggleRunning(commands, "prices")
        assertEquals(commands.size, updated.size)
        val before = commands.first { it.id == "prices" }
        val after = updated.first { it.id == "prices" }
        assertNotEquals(before.running, after.running)
        commands.filter { it.id != "prices" }.forEach { original ->
            assertEquals(original, updated.first { it.id == original.id })
        }
    }

    @Test
    fun toggleTwiceRestoresTheOriginalList() {
        val once = MetatronRules.toggleRunning(commands, "sync")
        val twice = MetatronRules.toggleRunning(once, "sync")
        assertEquals(commands, twice)
    }

    @Test
    fun toggleKeepsOrder() {
        val updated = MetatronRules.toggleRunning(commands, "backup")
        assertEquals(commands.map { it.id }, updated.map { it.id })
    }

    @Test
    fun unknownIdLeavesListUnchanged() {
        assertEquals(commands, MetatronRules.toggleRunning(commands, "does-not-exist"))
    }

    @Test
    fun actionLabelOffersPauseWhenRunningAndRunWhenPaused() {
        val running = commands.first { it.running }
        val paused = commands.first { !it.running }
        assertEquals("Pause", MetatronRules.actionLabel(running))
        assertEquals("Running", MetatronRules.statusLabel(running))
        assertEquals("Run", MetatronRules.actionLabel(paused))
        assertEquals("Paused", MetatronRules.statusLabel(paused))
    }

    @Test
    fun routePathsAreUniqueAndTabsExcludeSignIn() {
        val paths = Route.values().map { it.path }
        assertEquals(paths.size, paths.toSet().size)
        assertFalse(Route.tabs.contains(Route.SignIn))
        assertEquals(4, Route.tabs.size)
    }
}
