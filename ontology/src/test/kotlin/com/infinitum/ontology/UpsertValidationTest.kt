package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class UpsertValidationTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING, "age" to PropertyType.INTEGER)))
        return ObjectStore(o)
    }

    @Test fun missingPrimaryKeyRejectedAndNothingStored() {
        val s = store()
        try { s.upsert("User", mapOf("age" to 3)); fail("expected rejection") } catch (_: OntologyValidationException) {}
        assertEquals(0, s.all("User").size)
    }

    @Test fun wrongTypedValueRejectedAndExistingObjectUntouched() {
        val s = store()
        s.upsert("User", mapOf("userId" to "u1", "age" to 3))
        try { s.upsert("User", mapOf("userId" to "u1", "age" to "old")); fail("expected rejection") } catch (_: OntologyValidationException) {}
        assertEquals(3, s.get("User", "u1")!!.properties["age"])
    }

    @Test fun unknownTypeRejected() {
        val s = store()
        try { s.upsert("Nope", mapOf("userId" to "u1")); fail("expected rejection") } catch (_: Exception) {}
        assertNull(s.get("Nope", "u1"))
    }
}
