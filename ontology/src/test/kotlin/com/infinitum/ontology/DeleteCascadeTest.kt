package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteCascadeTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("primary", "User", "Device", Cardinality.ONE_TO_ONE))
        o.registerLinkType(LinkType("shares", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        listOf("u1", "u2").forEach { s.upsert("User", mapOf("userId" to it)) }
        listOf("d1", "d2").forEach { s.upsert("Device", mapOf("deviceId" to it)) }
        return s
    }

    @Test
    fun deletingSourceRemovesOnlyItsLinks() {
        val s = store()
        s.link("primary", "u1", "d1")
        s.link("shares", "u1", "d2")
        s.link("shares", "u2", "d2")
        assertTrue(s.delete("User", "u1"))
        assertNull(s.get("User", "u1"))
        assertEquals(1, s.links().size)
        assertTrue(s.hasLink("shares", "u2", "d2"))
    }

    @Test
    fun deletingTargetFreesCardinalitySlotAndSecondDeleteIsFalse() {
        val s = store()
        s.link("primary", "u1", "d1")
        assertTrue(s.delete("Device", "d1"))
        assertFalse(s.delete("Device", "d1"))
        assertTrue(s.links().isEmpty())
        s.link("primary", "u1", "d2")
        assertTrue(s.hasLink("primary", "u1", "d2"))
    }

    @Test
    fun sameKeyInDifferentTypeIsNotAffected() {
        val s = store()
        s.upsert("Device", mapOf("deviceId" to "u1"))
        s.link("shares", "u1", "d1")
        assertTrue(s.delete("Device", "u1"))
        assertTrue(s.hasLink("shares", "u1", "d1"))
    }
}
