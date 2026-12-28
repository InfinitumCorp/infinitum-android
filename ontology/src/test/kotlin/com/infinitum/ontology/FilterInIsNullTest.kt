package com.infinitum.ontology

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FilterInIsNullTest {
    private val type = ObjectType(
        id = "t", version = 1,
        properties = mapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER, "x" to PropertyType.DOUBLE),
        primaryKey = "id",
    )
    private fun obj(props: Map<String, Any?>) = OntologyObject("t", "k", 1, props, Instant.EPOCH)

    @Test fun inMatchesAnyMemberAndNeverMissing() {
        val f = Filter.In("n", setOf(1, 2L, 3))
        assertTrue(f.matches(obj(mapOf("id" to "k", "n" to 2))))
        assertTrue(f.matches(obj(mapOf("id" to "k", "n" to 3L))))
        assertFalse(f.matches(obj(mapOf("id" to "k", "n" to 4))))
        assertFalse(f.matches(obj(mapOf("id" to "k"))))
    }

    @Test fun inNeverMatchesNaN() {
        val f = Filter.In("x", setOf(1.0, Double.NaN))
        assertFalse(f.matches(obj(mapOf("id" to "k", "x" to Double.NaN))))
        assertTrue(f.matches(obj(mapOf("id" to "k", "x" to 1.0))))
    }

    @Test fun inRejectsEmptyWrongTypeAndUnknownProperty() {
        for (f in listOf(Filter.In("n", emptySet()), Filter.In("n", setOf("a")), Filter.In("zz", setOf(1)))) {
            try { f.validate(type); fail("expected rejection of $f") } catch (_: OntologyValidationException) {}
        }
        Filter.In("n", setOf(1, 2)).validate(type)
    }

    @Test fun isNullMatchesMissingAndExplicitNullOnly() {
        val f = Filter.IsNull("n")
        assertTrue(f.matches(obj(mapOf("id" to "k"))))
        assertTrue(f.matches(obj(mapOf("id" to "k", "n" to null))))
        assertFalse(f.matches(obj(mapOf("id" to "k", "n" to 0))))
        f.validate(type)
        try { Filter.IsNull("zz").validate(type); fail("unknown property accepted") } catch (_: OntologyValidationException) {}
    }

    @Test fun neMatchesMissingButNotNaNEquality() {
        val ne = Filter.Ne("n", 5)
        assertTrue(ne.matches(obj(mapOf("id" to "k"))))
        assertFalse(ne.matches(obj(mapOf("id" to "k", "n" to 5L))))
        assertTrue(ne.matches(obj(mapOf("id" to "k", "n" to 6))))
    }
}
