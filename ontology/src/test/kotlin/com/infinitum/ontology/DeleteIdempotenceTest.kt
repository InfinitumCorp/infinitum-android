package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteIdempotenceTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        return ObjectStore(o)
    }

    @Test fun deleteMissingReturnsFalseAndLeavesStoreIntact() {
        val s = store()
        s.upsert("User", mapOf("userId" to "u1"))
        assertFalse(s.delete("User", "ghost"))
        assertEquals(1, s.all("User").size)
    }

    @Test fun secondDeleteReturnsFalse() {
        val s = store()
        s.upsert("User", mapOf("userId" to "u1"))
        assertTrue(s.delete("User", "u1"))
        assertFalse(s.delete("User", "u1"))
        assertNull(s.get("User", "u1"))
    }
}
