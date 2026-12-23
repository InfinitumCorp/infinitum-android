package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkDuplicateTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("shares", "User", "Device", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        return s
    }

    @Test fun duplicateManyToManyLinkIsRejected() {
        val s = store()
        s.link("shares", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("shares", "u1", "d1") }
        assertEquals(1, s.links().size)
    }

    @Test fun checkLinkNeverWrites() {
        val s = store()
        s.checkLink("shares", "u1", "d1")
        assertFalse(s.hasLink("shares", "u1", "d1"))
        assertEquals(0, s.links().size)
    }

    @Test fun sameEndpointsUnderDifferentLinkTypesAreIndependent() {
        val s = store()
        s.link("shares", "u1", "d1")
        s.link("owns", "u1", "d1")
        assertTrue(s.unlink("shares", "u1", "d1"))
        assertTrue(s.hasLink("owns", "u1", "d1"))
    }
}
