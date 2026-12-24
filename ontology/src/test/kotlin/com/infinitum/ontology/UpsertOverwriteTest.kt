package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpsertOverwriteTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING, "name" to PropertyType.STRING)))
        return ObjectStore(o)
    }

    @Test fun upsertSameKeyKeepsOneObject() {
        val s = store()
        s.upsert("User", mapOf("userId" to "u1", "name" to "A"))
        s.upsert("User", mapOf("userId" to "u1", "name" to "B"))
        assertEquals(1, s.all("User").size)
        assertEquals("B", s.get("User", "u1")!!.properties["name"])
    }

    @Test fun getMissingReturnsNull() {
        val s = store()
        assertNull(s.get("User", "nope"))
        assertNull(s.get("Nope", "u1"))
    }
}
