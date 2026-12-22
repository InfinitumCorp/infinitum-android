package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LinkLifecycleTest {
    private lateinit var s: ObjectStore

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("primary", "User", "Device", Cardinality.ONE_TO_ONE))
        o.registerLinkType(LinkType("shares", "User", "Device", Cardinality.MANY_TO_MANY))
        s = ObjectStore(o)
        listOf("u1", "u2").forEach { s.upsert("User", mapOf("userId" to it)) }
        listOf("d1", "d2").forEach { s.upsert("Device", mapOf("deviceId" to it)) }
    }

    @Test
    fun unlinkFreesTheCardinalitySlot() {
        s.link("primary", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("primary", "u2", "d1") }
        assertTrue(s.unlink("primary", "u1", "d1"))
        assertFalse(s.unlink("primary", "u1", "d1"))
        s.link("primary", "u2", "d1")
        assertTrue(s.hasLink("primary", "u2", "d1"))
    }

    @Test
    fun rejectedLinksLeaveNoState() {
        s.link("primary", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("primary", "u1", "d2") }
        assertThrows(OntologyValidationException::class.java) { s.link("primary", "u1", "missing") }
        assertEquals(1, s.links().size)
    }

    @Test
    fun duplicateManyToManyLinkIsRejectedButDistinctPairsAreAllowed() {
        s.link("shares", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("shares", "u1", "d1") }
        s.link("shares", "u1", "d2")
        s.link("shares", "u2", "d1")
        assertEquals(3, s.links().size)
    }
}
