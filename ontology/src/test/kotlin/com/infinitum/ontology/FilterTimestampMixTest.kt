package com.infinitum.ontology

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterTimestampMixTest {
    private fun obj(v: Any) = OntologyObject("t", "k", 1, mapOf("id" to "k", "at" to v), Instant.EPOCH)

    @Test fun longTimestampMatchesInstantFilter() {
        val at = Instant.ofEpochMilli(5_000)
        assertTrue(Filter.Eq("at", at).matches(obj(5_000L)))
        assertTrue(Filter.Compare("at", Filter.Op.GT, at).matches(obj(6_000L)))
        assertFalse(Filter.Compare("at", Filter.Op.GT, at).matches(obj(5_000L)))
    }

    @Test fun instantTimestampMatchesLongFilter() {
        assertTrue(Filter.Eq("at", 5_000L).matches(obj(Instant.ofEpochMilli(5_000))))
        assertTrue(Filter.Compare("at", Filter.Op.LTE, 5_000L).matches(obj(Instant.ofEpochMilli(4_999))))
        assertFalse(Filter.Compare("at", Filter.Op.LT, 5_000L).matches(obj(Instant.ofEpochMilli(5_000))))
    }

    @Test fun subMillisecondInstantStillDistinctFromLong() {
        val v = Instant.ofEpochMilli(5_000).plusNanos(1)
        assertFalse(Filter.Eq("at", 5_000L).matches(obj(v)))
        assertTrue(Filter.Compare("at", Filter.Op.GT, 5_000L).matches(obj(v)))
    }

    @Test fun instantNeverMatchesDoubleOrString() {
        assertFalse(Filter.Eq("at", 5.0).matches(obj(Instant.ofEpochMilli(5))))
        assertFalse(Filter.Eq("at", "x").matches(obj(Instant.ofEpochMilli(5))))
    }
}
