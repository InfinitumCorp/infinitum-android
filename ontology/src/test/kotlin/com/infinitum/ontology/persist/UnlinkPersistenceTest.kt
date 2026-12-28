package com.infinitum.ontology.persist

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlinkPersistenceTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Device", 1, properties = linkedMapOf("deviceId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.MANY_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("User", mapOf("userId" to "u1"))
        s.upsert("Device", mapOf("deviceId" to "d1"))
        s.upsert("Device", mapOf("deviceId" to "d2"))
        s.link("owns", "u1", "d1")
        s.link("owns", "u1", "d2")
        return s
    }

    @Test fun removedLinkStaysRemovedAfterRoundTrip() {
        val s = store()
        assertTrue(s.unlink("owns", "u1", "d1"))
        val back = OntologySnapshot.decode(OntologySnapshot.encode(s))
        assertEquals(1, back.links().size)
        assertFalse(back.hasLink("owns", "u1", "d1"))
        assertTrue(back.hasLink("owns", "u1", "d2"))
    }

    @Test fun relinkAfterRestoreWorksAndSurvivesSecondRoundTrip() {
        val s = store()
        s.unlink("owns", "u1", "d1")
        val back = OntologySnapshot.decode(OntologySnapshot.encode(s))
        back.link("owns", "u1", "d1")
        val again = OntologySnapshot.decode(OntologySnapshot.encode(back))
        assertEquals(2, again.links().size)
        assertTrue(again.hasLink("owns", "u1", "d1"))
    }
}
