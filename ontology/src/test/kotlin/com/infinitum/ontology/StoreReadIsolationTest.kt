package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreReadIsolationTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        return ObjectStore(o)
    }

    @Test fun readsOnUnknownOrEmptyTypeAreEmptyNotErrors() {
        val s = store()
        assertTrue(s.all("User").isEmpty())
        assertTrue(s.all("Nope").isEmpty())
        assertNull(s.get("Nope", "x"))
    }

    @Test fun allReturnsSnapshotThatLaterWritesDoNotMutate() {
        val s = store()
        s.upsert("User", mapOf("userId" to "u1"))
        val before = s.all("User")
        s.upsert("User", mapOf("userId" to "u2"))
        assertEquals(1, before.size)
        assertEquals(2, s.all("User").size)
    }
}
