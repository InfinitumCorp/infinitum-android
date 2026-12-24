package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlinkTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        s.upsert("Device", mapOf("deviceId" to "d2"))
        return s
    }

    @Test fun unlinkMissingLinkReturnsFalseAndChangesNothing() {
        val s = store()
        s.link("owns", "u1", "d1")
        assertFalse(s.unlink("owns", "u1", "d2"))
        assertEquals(1, s.links().size)
    }

    @Test fun unlinkIsIdempotentAndAllowsRelink() {
        val s = store()
        s.link("owns", "u1", "d1")
        assertTrue(s.unlink("owns", "u1", "d1"))
        assertFalse(s.unlink("owns", "u1", "d1"))
        s.link("owns", "u1", "d1")
        assertTrue(s.hasLink("owns", "u1", "d1"))
    }
}
