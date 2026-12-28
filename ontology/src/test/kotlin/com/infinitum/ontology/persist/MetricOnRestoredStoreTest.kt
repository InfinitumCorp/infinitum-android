package com.infinitum.ontology.persist

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class MetricOnRestoredStoreTest {
    private fun store(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Reading", 1, properties = linkedMapOf("id" to PropertyType.STRING, "zone" to PropertyType.STRING, "level" to PropertyType.DOUBLE))
        )
        val s = ObjectStore(o)
        s.upsert("Reading", mapOf("id" to "a", "zone" to "x", "level" to 1.0))
        s.upsert("Reading", mapOf("id" to "b", "zone" to "x", "level" to 3.0))
        s.upsert("Reading", mapOf("id" to "c", "zone" to "y", "level" to 5.0))
        return s
    }

    @Test fun groupedMetricMatchesBeforeAndAfterRoundTrip() {
        val s = store()
        val back = OntologySnapshot.decode(OntologySnapshot.encode(s))
        val metric = GovernedMetric("lvl", "Reading", Aggregation.SUM, "level")
        val before = GovernedMetricRegistry(s.ontology).apply { register(metric) }.evaluate(s, "lvl", listOf("zone"))
        val after = GovernedMetricRegistry(back.ontology).apply { register(metric) }.evaluate(back, "lvl", listOf("zone"))
        assertEquals(before.rows, after.rows)
        assertEquals(listOf(4.0, 5.0), after.rows.map { it.value })
    }
}
