package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AllUnknownTypeTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING)))
        return ObjectStore(o)
    }

    @Test fun allOnUnknownOrEmptyTypeIsEmpty() {
        val s = store()
        assertTrue(s.all("Nope").isEmpty())
        assertTrue(s.all("User").isEmpty())
    }

    @Test fun upsertUnknownTypeRejectedAndNothingStored() {
        val s = store()
        try {
            s.upsert("Nope", mapOf("userId" to "u1"))
            fail("expected rejection")
        } catch (e: OntologyValidationException) {
            assertTrue(e.message!!.contains("Unknown object type"))
        }
        assertEquals(0, s.all("Nope").size)
    }
}
