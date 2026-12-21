package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ObjectStoreDryRunTest {
    private lateinit var s: ObjectStore

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("friend", "User", "User", Cardinality.MANY_TO_MANY, isBidirectional = true))
        o.registerLinkType(LinkType("boss", "User", "User", Cardinality.MANY_TO_ONE))
        s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "a"))
        s.upsert("User", mapOf("userId" to "b"))
    }

    @Test
    fun checkWriteValidatesWithoutWriting() {
        assertEquals("User", s.checkWrite("User", mapOf("userId" to "c")).id)
        assertNull(s.get("User", "c"))
        assertThrows(OntologyValidationException::class.java) { s.checkWrite("User", mapOf("userId" to 5)) }
        assertThrows(OntologyValidationException::class.java) { s.checkWrite("Nope", mapOf("userId" to "c")) }
        assertEquals(2, s.all("User").size)
    }

    @Test
    fun checkLinkValidatesWithoutWriting() {
        assertEquals("friend", s.checkLink("friend", "a", "b").id)
        assertFalse(s.hasLink("friend", "a", "b"))
        assertTrue(s.links().isEmpty())
        assertThrows(OntologyValidationException::class.java) { s.checkLink("friend", "a", "zzz") }
        assertThrows(OntologyValidationException::class.java) { s.checkLink("nope", "a", "b") }
        s.link("friend", "a", "b")
        assertThrows(OntologyValidationException::class.java) { s.checkLink("friend", "a", "b") }
    }

    @Test
    fun deletingAnEndpointOfSameTypeLinksRemovesThemFromBothEnds() {
        s.link("friend", "a", "b")
        s.link("boss", "b", "a")
        assertTrue(s.delete("User", "a"))
        assertTrue(s.links().isEmpty())
        assertTrue(s.neighbours("User", "b").isEmpty())
        assertFalse(s.delete("User", "a"))
    }
}
