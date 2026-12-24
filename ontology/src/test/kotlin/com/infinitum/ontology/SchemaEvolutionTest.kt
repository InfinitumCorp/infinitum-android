package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class SchemaEvolutionTest {
    private fun base() = ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING))

    @Test fun additiveVersionBumpIsRecordedInHistory() {
        val o = Ontology()
        o.registerObjectType(base())
        o.registerObjectType(base().copy(version = 2, properties = linkedMapOf(
            "userId" to PropertyType.STRING, "name" to PropertyType.STRING)))
        assertEquals(listOf(1, 2), o.versionHistory("User").map { it.version })
        assertEquals(2, o.getObjectType("User")!!.version)
    }

    @Test fun rejectedBumpLeavesHistoryAndCurrentVersionUntouched() {
        val o = Ontology()
        o.registerObjectType(base())
        try {
            o.registerObjectType(base().copy(version = 2, properties = linkedMapOf("userId" to PropertyType.INTEGER)))
            fail("type change must be rejected")
        } catch (e: OntologyValidationException) { /* expected */ }
        assertEquals(listOf(1), o.versionHistory("User").map { it.version })
        assertEquals(1, o.getObjectType("User")!!.version)
    }
}
