package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class LinkEndpointTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        return s
    }

    private fun rejects(f: () -> Unit) {
        try { f(); fail("expected OntologyValidationException") } catch (_: OntologyValidationException) {}
    }

    @Test
    fun unknownLinkTypeMissingSourceAndMissingTargetAreRejected() {
        val s = store()
        rejects { s.link("nope", "u1", "d1") }
        rejects { s.link("owns", "ghost", "d1") }
        rejects { s.link("owns", "u1", "ghost") }
        assertEquals(0, s.links().size)
    }

    @Test
    fun reversedEndpointsAreRejectedByTypeConstraint() {
        val s = store()
        rejects { s.link("owns", "d1", "u1") }
        assertFalse(s.hasLink("owns", "d1", "u1"))
    }
}
