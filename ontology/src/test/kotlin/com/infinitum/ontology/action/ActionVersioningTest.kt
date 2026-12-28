package com.infinitum.ontology.action

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class ActionVersioningTest {
    private lateinit var actions: ActionRegistry

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Note", 1, properties = linkedMapOf("noteId" to PropertyType.STRING, "body" to PropertyType.STRING, "pinned" to PropertyType.BOOLEAN))
        )
        actions = ActionRegistry(o)
    }

    private fun edit(version: Int, roles: Set<String> = setOf("owner")) = ActionType(
        "note.edit", "Note", ActionKind.MODIFY_OBJECT, roles,
        listOf(ActionParameter("body", PropertyType.STRING)), version = version,
    )

    @Test
    fun identicalReRegistrationIsNoOpAndKeepsSingleHistoryEntry() {
        actions.register(edit(1))
        actions.register(edit(1))
        assertEquals(1, actions.versionHistory("note.edit").size)
        assertEquals(1, actions.all().size)
    }

    @Test
    fun changeNeedsHigherVersionAndOldVersionsAreKept() {
        actions.register(edit(1))
        assertThrows(OntologyValidationException::class.java) { actions.register(edit(1, setOf("admin"))) }
        actions.register(edit(2, setOf("owner", "admin")))
        assertEquals(2, actions.get("note.edit")!!.version)
        assertEquals(listOf(1, 2), actions.versionHistory("note.edit").map { it.version })
        assertThrows(OntologyValidationException::class.java) { actions.register(edit(1)) }
        assertEquals(2, actions.get("note.edit")!!.version)
    }

    @Test
    fun rejectedRegistrationLeavesRegistryUntouched() {
        assertThrows(OntologyValidationException::class.java) { actions.register(edit(0)) }
        assertNull(actions.get("note.edit"))
        assertEquals(emptyList<ActionType>(), actions.versionHistory("note.edit"))
    }

    @Test
    fun invalidIdsAndRolesAreRejected() {
        for (id in listOf("", "1bad", "bad id", "a".repeat(65))) {
            assertThrows(OntologyValidationException::class.java) { actions.register(edit(1).copy(id = id)) }
        }
        assertThrows(OntologyValidationException::class.java) { actions.register(edit(1, emptySet())) }
        assertThrows(OntologyValidationException::class.java) { actions.register(edit(1, setOf(" "))) }
    }

    @Test
    fun unknownVersionHistoryIsEmpty() {
        assertEquals(emptyList<ActionType>(), actions.versionHistory("nope"))
    }
}
