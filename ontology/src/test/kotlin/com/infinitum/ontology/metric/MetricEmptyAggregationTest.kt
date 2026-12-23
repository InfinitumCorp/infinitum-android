package com.infinitum.ontology.metric

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricEmptyAggregationTest {
    private fun setup(): Pair<ObjectStore, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Reading", 1, properties = linkedMapOf("id" to PropertyType.STRING, "level" to PropertyType.DOUBLE))
        )
        return ObjectStore(o) to GovernedMetricRegistry(o)
    }

    @Test
    fun emptyStoreGivesOneUngroupedRowWithDefinedValues() {
        val (s, m) = setup()
        m.register(GovernedMetric("n", "Reading", Aggregation.COUNT))
        m.register(GovernedMetric("total", "Reading", Aggregation.SUM, "level"))
        m.register(GovernedMetric("mean", "Reading", Aggregation.AVG, "level"))
        m.register(GovernedMetric("peak", "Reading", Aggregation.MAX, "level"))
        assertEquals(0.0, m.evaluate(s, "n").rows.single().value!!, 0.0)
        assertEquals(0.0, m.evaluate(s, "total").rows.single().value!!, 0.0)
        assertNull(m.evaluate(s, "mean").rows.single().value)
        assertNull(m.evaluate(s, "peak").rows.single().value)
    }

    @Test
    fun emptyStoreWithGroupByHasNoRows() {
        val (s, m) = setup()
        m.register(GovernedMetric("n", "Reading", Aggregation.COUNT))
        assertTrue(m.evaluate(s, "n", listOf("id")).rows.isEmpty())
    }

    @Test
    fun duplicateOrUnknownGroupByRejected() {
        val (s, m) = setup()
        m.register(GovernedMetric("n", "Reading", Aggregation.COUNT))
        for (g in listOf(listOf("id", "id"), listOf("nope"))) {
            try {
                m.evaluate(s, "n", g)
                throw AssertionError("expected rejection for $g")
            } catch (e: OntologyValidationException) {
                // expected
            }
        }
    }
}
