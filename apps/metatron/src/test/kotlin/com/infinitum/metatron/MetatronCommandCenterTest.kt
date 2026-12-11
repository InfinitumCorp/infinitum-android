package com.infinitum.metatron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MetatronCommandCenterTest {

    private val start = MetatronRules.demoCommands

    @Test
    fun toggledStatesSurviveARoundTrip() {
        val center = MetatronCommandCenter()
        center.toggle("sync")
        center.toggle("backup")

        val restored = MetatronCommandCenter()
        restored.restore(center.encode())

        assertEquals(center.commands.value, restored.commands.value)
    }

    @Test
    fun resetReturnsToTheStartingStates() {
        val center = MetatronCommandCenter()
        center.toggle("sync")
        center.reset()
        assertEquals(start, center.commands.value)
    }

    @Test
    fun unknownSavedCommandsAreIgnoredAndNewOnesKeepTheirStart() {
        val center = MetatronCommandCenter()
        center.restore("""{"version":1,"commands":[{"id":"sync","running":false},{"id":"gone","running":true}]}""")

        assertEquals(start.map { if (it.id == "sync") it.copy(running = false) else it }, center.commands.value)
    }

    @Test
    fun damagedDataThrowsAndChangesNothing() {
        val center = MetatronCommandCenter()
        listOf("not json", "{}", """{"version":2,"commands":[]}""", """{"version":1,"commands":[{"id":"sync"}]}""")
            .forEach { bad -> assertThrows(bad, Exception::class.java) { center.restore(bad) } }
        assertEquals(start, center.commands.value)
    }
}
