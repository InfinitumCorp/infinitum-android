package com.infinitum.ontology

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FilterCombinatorTest {
    private val type = ObjectType(
        id = "t", version = 1,
        properties = mapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER, "ok" to PropertyType.BOOLEAN),
        primaryKey = "id",
    )
    private fun obj(props: Map<String, Any?>) = OntologyObject("t", "k", 1, props, Instant.EPOCH)
    private val o = obj(mapOf("id" to "k", "n" to 5))

    private fun rejects(f: Filter) {
        try { f.validate(type); fail("expected rejection of $f") } catch (_: OntologyValidationException) {}
    }

    @Test fun andOrNotCombine() {
        val gt = Filter.Compare("n", Filter.Op.GT, 3)
        val eq = Filter.Eq("n", 9)
        assertFalse(Filter.And(listOf(gt, eq)).matches(o))
        assertTrue(Filter.Or(listOf(gt, eq)).matches(o))
        assertTrue(Filter.Not(eq).matches(o))
    }

    @Test fun missingPropertySemantics() {
        assertTrue(Filter.IsNull("ok").matches(o))
        assertFalse(Filter.Eq("ok", true).matches(o))
        assertTrue(Filter.Ne("ok", true).matches(o))
        assertFalse(Filter.In("ok", setOf(true)).matches(o))
    }

    @Test fun emptyAndMatchesEverythingEmptyOrRejected() {
        assertTrue(Filter.And(emptyList()).matches(o))
        rejects(Filter.Or(emptyList()))
        rejects(Filter.In("n", emptySet()))
    }

    @Test fun validationRecursesAndChecksTypes() {
        rejects(Filter.Not(Filter.Eq("nope", 1)))
        rejects(Filter.And(listOf(Filter.Eq("n", "five"))))
        rejects(Filter.Compare("ok", Filter.Op.GT, true))
        rejects(Filter.IsNull("nope"))
    }
}
