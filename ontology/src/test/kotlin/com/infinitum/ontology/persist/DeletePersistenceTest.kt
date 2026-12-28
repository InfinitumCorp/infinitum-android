package com.infinitum.ontology.persist

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DeletePersistenceTest {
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

    @Test fun deletedObjectAndItsLinksStayGoneAfterRoundTrip() {
        val s = store()
        assertFalse(!s.delete("Device", "d1"))
        val back = OntologySnapshot.decode(OntologySnapshot.encode(s))
        assertNull(back.get("Device", "d1"))
        assertNotNull(back.get("Device", "d2"))
        assertEquals(1, back.links().size)
        assertFalse(back.hasLink("owns", "u1", "d1"))
    }

    @Test fun recreateAfterRestoreDoesNotResurrectOldLinks() {
        val s = store()
        s.delete("Device", "d1")
        val back = OntologySnapshot.decode(OntologySnapshot.encode(s))
        back.upsert("Device", mapOf("deviceId" to "d1"))
        assertFalse(back.hasLink("owns", "u1", "d1"))
        assertEquals(1, back.links().size)
    }
}
