package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeighbourDirectionTest {
    private fun store(bidirectional: Boolean): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY, isBidirectional = bidirectional))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        s.link("owns", "u1", "d1")
        return s
    }

    @Test fun directedLinkRespectsDirection() {
        val s = store(false)
        assertEquals(1, s.neighbours("User", "u1", Direction.OUTGOING).size)
        assertTrue(s.neighbours("User", "u1", Direction.INCOMING).isEmpty())
        assertEquals(1, s.neighbours("Device", "d1", Direction.INCOMING).size)
        assertTrue(s.neighbours("Device", "d1", Direction.OUTGOING).isEmpty())
    }

    @Test fun bidirectionalLinkVisibleFromBothEndsInEveryDirection() {
        val s = store(true)
        for (d in Direction.values()) {
            assertEquals(1, s.neighbours("User", "u1", d).size)
            assertEquals(1, s.neighbours("Device", "d1", d).size)
        }
    }

    @Test fun linkTypeFilterRestrictsHop() {
        val s = store(false)
        assertTrue(s.neighbours("User", "u1", linkTypeId = "other").isEmpty())
        assertEquals(1, s.neighbours("User", "u1", linkTypeId = "owns").size)
    }
}
