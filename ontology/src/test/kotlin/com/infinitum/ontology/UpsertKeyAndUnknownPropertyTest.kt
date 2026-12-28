package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class UpsertKeyAndUnknownPropertyTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(ObjectType("User", 1, properties = linkedMapOf("userId" to PropertyType.STRING, "age" to PropertyType.INTEGER)))
        return ObjectStore(o)
    }

    private fun rejected(s: ObjectStore, props: Map<String, Any?>) {
        try { s.upsert("User", props); fail("expected rejection of $props") } catch (_: OntologyValidationException) {}
        assertEquals(0, s.all("User").size)
    }

    @Test fun nullPrimaryKeyRejected() = rejected(store(), mapOf("userId" to null, "age" to 1))

    @Test fun undeclaredPropertyRejected() = rejected(store(), mapOf("userId" to "u1", "bogus" to 1))

    @Test fun checkWriteAppliesSameRulesAndWritesNothing() {
        val s = store()
        try { s.checkWrite("User", mapOf("userId" to "u1", "bogus" to 1)); fail("expected rejection") } catch (_: OntologyValidationException) {}
        assertEquals(0, s.all("User").size)
    }
}
