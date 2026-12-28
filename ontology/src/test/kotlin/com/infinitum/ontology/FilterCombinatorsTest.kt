package com.infinitum.ontology

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FilterCombinatorsTest {
    private val type = ObjectType(
        id = "t", version = 1,
        properties = mapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER),
        primaryKey = "id",
    )
    private fun obj(n: Any?) = OntologyObject("t", "k", 1, buildMap { put("id", "k"); if (n != null) put("n", n) }, Instant.EPOCH)

    @Test fun andOrNotTruthTable() {
        val gt1 = Filter.Compare("n", Filter.Op.GT, 1)
        val lt5 = Filter.Compare("n", Filter.Op.LT, 5)
        assertTrue(Filter.And(listOf(gt1, lt5)).matches(obj(3)))
        assertFalse(Filter.And(listOf(gt1, lt5)).matches(obj(7)))
        assertTrue(Filter.Or(listOf(gt1, lt5)).matches(obj(7)))
        assertFalse(Filter.Or(listOf(Filter.Eq("n", 9), Filter.Eq("n", 8))).matches(obj(7)))
        assertTrue(Filter.Not(gt1).matches(obj(0)))
        assertFalse(Filter.Not(gt1).matches(obj(2)))
    }

    @Test fun notMatchesMissingValuesBecauseInnerDoesNot() {
        assertTrue(Filter.Not(Filter.Eq("n", 1)).matches(obj(null)))
    }

    @Test fun emptyAndMatchesEverythingEmptyOrIsRejected() {
        assertTrue(Filter.And(emptyList()).matches(obj(1)))
        try { Filter.Or(emptyList()).validate(type); fail("empty OR must be rejected") } catch (_: OntologyValidationException) {}
    }

    @Test fun validationRecursesIntoNestedParts() {
        val bad = Filter.Not(Filter.And(listOf(Filter.Eq("n", 1), Filter.Or(listOf(Filter.Eq("zz", 1))))))
        try { bad.validate(type); fail("nested unknown property must be rejected") } catch (_: OntologyValidationException) {}
        Filter.Not(Filter.And(listOf(Filter.Eq("n", 1), Filter.IsNull("n")))).validate(type)
    }
}
