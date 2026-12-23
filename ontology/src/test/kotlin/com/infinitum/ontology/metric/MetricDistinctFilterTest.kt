package com.infinitum.ontology.metric

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Test

class MetricDistinctFilterTest {
    private fun setup(): Pair<ObjectStore, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Reading", 1,
                properties = linkedMapOf("id" to PropertyType.STRING, "room" to PropertyType.STRING, "level" to PropertyType.DOUBLE)
            )
        )
        val s = ObjectStore(o)
        listOf(Triple("1", "a", 2.0), Triple("2", "a", 6.0), Triple("3", "b", 10.0), Triple("4", "c", 10.0)).forEach { (id, r, l) ->
            s.upsert("Reading", mapOf("id" to id, "room" to r, "level" to l))
        }
        return s to GovernedMetricRegistry(o)
    }

    @Test
    fun countDistinctCountsUniqueValues() {
        val (s, m) = setup()
        m.register(GovernedMetric("rooms", "Reading", Aggregation.COUNT_DISTINCT, "room"))
        m.register(GovernedMetric("levels", "Reading", Aggregation.COUNT_DISTINCT, "level"))
        assertEquals(3.0, m.evaluate(s, "rooms").rows.single().value!!, 0.0)
        assertEquals(3.0, m.evaluate(s, "levels").rows.single().value!!, 0.0)
    }

    @Test
    fun filterRestrictsMetricInput() {
        val (s, m) = setup()
        m.register(GovernedMetric("a_total", "Reading", Aggregation.SUM, "level", Filter.Eq("room", "a")))
        val row = m.evaluate(s, "a_total").rows.single()
        assertEquals(8.0, row.value!!, 0.0)
        assertEquals(2, row.count)
    }
}
