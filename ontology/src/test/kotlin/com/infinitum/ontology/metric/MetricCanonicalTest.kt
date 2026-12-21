package com.infinitum.ontology.metric

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Test

class MetricCanonicalTest {
    private fun setup(): Triple<Ontology, ObjectStore, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Reading", 1, properties = linkedMapOf("id" to PropertyType.STRING, "level" to PropertyType.DOUBLE))
        )
        val s = ObjectStore(o)
        s.upsert("Reading", mapOf("id" to "a", "level" to 1))
        s.upsert("Reading", mapOf("id" to "b", "level" to 1L))
        s.upsert("Reading", mapOf("id" to "c", "level" to 1.0))
        s.upsert("Reading", mapOf("id" to "d", "level" to 2.5))
        return Triple(o, s, GovernedMetricRegistry(o))
    }

    @Test
    fun numericallyEqualValuesShareOneGroup() {
        val (_, s, m) = setup()
        m.register(GovernedMetric("n", "Reading", Aggregation.COUNT))
        val rows = m.evaluate(s, "n", listOf("level")).rows
        assertEquals(2, rows.size)
        assertEquals(3, rows[0].count)
        assertEquals(1, rows[1].count)
    }

    @Test
    fun countDistinctTreatsEqualNumbersAsOne() {
        val (_, s, m) = setup()
        m.register(GovernedMetric("d", "Reading", Aggregation.COUNT_DISTINCT, "level"))
        assertEquals(2.0, m.evaluate(s, "d").rows.single().value!!, 0.0)
    }
}
