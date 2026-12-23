package com.infinitum.ontology.metric

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Test

class MetricGroupedAggregationTest {
    private fun setup(): Pair<ObjectStore, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Reading", 1,
                properties = linkedMapOf("id" to PropertyType.STRING, "room" to PropertyType.STRING, "level" to PropertyType.DOUBLE)
            )
        )
        val s = ObjectStore(o)
        listOf(Triple("1", "a", 2.0), Triple("2", "a", 6.0), Triple("3", "b", 10.0)).forEach { (id, r, l) ->
            s.upsert("Reading", mapOf("id" to id, "room" to r, "level" to l))
        }
        return s to GovernedMetricRegistry(o)
    }

    @Test
    fun groupedMinMaxAvgPerGroup() {
        val (s, m) = setup()
        m.register(GovernedMetric("lo", "Reading", Aggregation.MIN, "level"))
        m.register(GovernedMetric("hi", "Reading", Aggregation.MAX, "level"))
        m.register(GovernedMetric("mean", "Reading", Aggregation.AVG, "level"))
        for ((id, want) in listOf("lo" to listOf(2.0, 10.0), "hi" to listOf(6.0, 10.0), "mean" to listOf(4.0, 10.0))) {
            val rows = m.evaluate(s, id, listOf("room")).rows
            assertEquals(id, want, rows.map { it.value })
            assertEquals(listOf("a", "b"), rows.map { it.group["room"] })
            assertEquals(listOf(2, 1), rows.map { it.count })
        }
    }
}
