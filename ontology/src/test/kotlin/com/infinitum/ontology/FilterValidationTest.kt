package com.infinitum.ontology

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FilterValidationTest {
    private val type = ObjectType(
        id = "t", version = 1,
        properties = mapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER, "ok" to PropertyType.BOOLEAN),
        primaryKey = "id",
    )
    private fun rejects(f: Filter) {
        try { f.validate(type); fail("expected rejection of $f") } catch (_: OntologyValidationException) {}
    }

    @Test fun orderCompareOnBooleanRejected() = rejects(Filter.Compare("ok", Filter.Op.GT, true))

    @Test fun unknownPropertyRejected() {
        rejects(Filter.Eq("nope", 1))
        rejects(Filter.IsNull("nope"))
    }

    @Test fun wrongValueTypeRejected() = rejects(Filter.Eq("n", "five"))

    @Test fun compareIgnoresMissingValue() {
        val o = OntologyObject("t", "k", 1, mapOf("id" to "k"), Instant.EPOCH)
        assertFalse(Filter.Compare("n", Filter.Op.LT, 3).matches(o))
        assertTrue(Filter.IsNull("n").matches(o))
    }
}
