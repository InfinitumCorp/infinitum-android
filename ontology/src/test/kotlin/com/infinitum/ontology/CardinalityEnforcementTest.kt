package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CardinalityEnforcementTest {
    private fun store(c: Cardinality): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", c))
        val s = ObjectStore(o)
        for (u in listOf("u1", "u2")) s.upsert("User", mapOf("userId" to u))
        for (d in listOf("d1", "d2")) s.upsert("Device", mapOf("deviceId" to d))
        return s
    }

    @Test fun oneToManyRejectsSecondSourceForSameTarget() {
        val s = store(Cardinality.ONE_TO_MANY)
        s.link("owns", "u1", "d1")
        s.link("owns", "u1", "d2")
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u2", "d1") }
        assertEquals(2, s.links().size)
    }

    @Test fun manyToOneRejectsSecondTargetForSameSource() {
        val s = store(Cardinality.MANY_TO_ONE)
        s.link("owns", "u1", "d1")
        s.link("owns", "u2", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u1", "d2") }
        assertEquals(2, s.links().size)
    }

    @Test fun oneToOneEnforcesBothSidesAndFreesOnUnlink() {
        val s = store(Cardinality.ONE_TO_ONE)
        s.link("owns", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u1", "d2") }
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u2", "d1") }
        assertTrue(s.unlink("owns", "u1", "d1"))
        s.link("owns", "u2", "d1")
        assertEquals(1, s.links().size)
    }
}
