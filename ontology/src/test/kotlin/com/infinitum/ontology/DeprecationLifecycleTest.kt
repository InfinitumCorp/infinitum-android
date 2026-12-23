package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DeprecationLifecycleTest {
    private fun ontology(): Ontology {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        return o
    }

    private fun rejects(f: () -> Unit) {
        try { f(); fail("expected OntologyValidationException") } catch (_: OntologyValidationException) {}
    }

    @Test
    fun deprecationBumpsVersionRecordsNoteAndKeepsHistory() {
        val o = ontology()
        val d = o.deprecateObjectType("Device", "replaced by Gadget")
        assertEquals(2, d.version)
        assertTrue(d.deprecated)
        assertEquals("replaced by Gadget", d.deprecationNote)
        assertEquals(listOf(1, 2), o.versionHistory("Device").map { it.version })
        assertTrue(!o.versionHistory("Device")[0].deprecated)
    }

    @Test
    fun deprecatingTwiceIsIdempotentAndUnknownTypeIsRejected() {
        val o = ontology()
        val first = o.deprecateObjectType("Device", "n1")
        assertEquals(first, o.deprecateObjectType("Device", "n2"))
        assertEquals(2, o.versionHistory("Device").size)
        rejects { o.deprecateObjectType("Ghost", "x") }
    }

    @Test
    fun deprecatedTypeRefusesWritesAndNewLinkTypesButKeepsExistingData() {
        val o = ontology()
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        o.deprecateObjectType("Device", "retired")
        rejects { s.upsert("Device", mapOf("deviceId" to "d2")) }
        rejects { o.registerLinkType(LinkType("uses", "User", "Device", Cardinality.MANY_TO_MANY)) }
        assertNotNull(s.get("Device", "d1"))
        assertEquals(1, s.all("Device").size)
    }
}
