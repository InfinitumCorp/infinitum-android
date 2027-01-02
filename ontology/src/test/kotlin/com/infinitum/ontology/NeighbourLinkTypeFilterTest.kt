package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Test

class NeighbourLinkTypeFilterTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("uses", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        s.upsert("Device", mapOf("deviceId" to "d2"))
        s.link("owns", "u1", "d1")
        s.link("uses", "u1", "d2")
        return s
    }

    @Test fun linkTypeFilterRestrictsTheHop() {
        val s = store()
        assertEquals(listOf("d1"), s.neighbours("User", "u1", Direction.OUTGOING, "owns").map { it.obj.key })
        assertEquals(listOf("d2"), s.neighbours("User", "u1", Direction.OUTGOING, "uses").map { it.obj.key })
        assertEquals(setOf("d1", "d2"), s.neighbours("User", "u1").map { it.obj.key }.toSet())
    }

    @Test fun unknownLinkTypeYieldsNothingAndIncomingIsReported() {
        val s = store()
        assertEquals(emptyList<Neighbour>(), s.neighbours("User", "u1", Direction.BOTH, "nope"))
        val inc = s.neighbours("Device", "d1", Direction.INCOMING, "owns")
        assertEquals(listOf("u1"), inc.map { it.obj.key })
        assertEquals(false, inc.single().outgoing)
        assertEquals(emptyList<Neighbour>(), s.neighbours("Device", "d1", Direction.OUTGOING, "owns"))
    }
}
