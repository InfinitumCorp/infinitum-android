package com.infinitum.ontology

import java.time.Instant
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class FilterPrecisionTest {
    private fun obj(v: Any?) = OntologyObject("t", "k", 1, mapOf("p" to v), Instant.EPOCH)

    @Test fun largeLongsAreNotConflated() {
        val big = 9_007_199_254_740_993L
        assertFalse(Filter.Eq("p", big).matches(obj(9_007_199_254_740_992L)))
        assertTrue(Filter.Eq("p", big).matches(obj(big)))
        assertTrue(Filter.Compare("p", Filter.Op.GT, 9_007_199_254_740_992L).matches(obj(big)))
    }

    @Test fun instantsDifferingBySubMillisecondAreDistinct() {
        val a = Instant.ofEpochSecond(100, 1_000)
        val b = Instant.ofEpochSecond(100, 2_000)
        assertFalse(Filter.Eq("p", a).matches(obj(b)))
        assertTrue(Filter.Compare("p", Filter.Op.LT, b).matches(obj(a)))
    }

    @Test fun mixedNumericTypesStillEqual() {
        assertTrue(Filter.Eq("p", 3).matches(obj(3L)))
        assertTrue(Filter.Eq("p", 3.0).matches(obj(3)))
        assertEquals(-1L, Filter.compareValues(1, 1.5)!!.toLong())
    }

    @Test fun infinityOrderedNanNever() {
        assertTrue(Filter.Compare("p", Filter.Op.GT, 5.0).matches(obj(Double.POSITIVE_INFINITY)))
        assertFalse(Filter.Compare("p", Filter.Op.GTE, 5.0).matches(obj(Double.NaN)))
    }

    @Test fun nanNeverEqualsAnythingIncludingItself() {
        assertFalse(Filter.Eq("p", Double.NaN).matches(obj(Double.NaN)))
        assertFalse(Filter.In("p", setOf(Double.NaN)).matches(obj(Double.NaN)))
        assertTrue(Filter.Ne("p", Double.NaN).matches(obj(Double.NaN)))
    }
}
