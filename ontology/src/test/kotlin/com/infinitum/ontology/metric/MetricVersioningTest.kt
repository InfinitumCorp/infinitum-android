package com.infinitum.ontology.metric

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricVersioningTest {
    private fun setup(): Pair<ObjectStore, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Reading", 1, properties = linkedMapOf("id" to PropertyType.STRING, "level" to PropertyType.DOUBLE))
        )
        val s = ObjectStore(o)
        s.upsert("Reading", mapOf("id" to "a", "level" to 1.0))
        s.upsert("Reading", mapOf("id" to "b", "level" to 3.0))
        return s to GovernedMetricRegistry(o)
    }

    @Test
    fun higherVersionReplacesLiveAndKeepsHistory() {
        val (s, m) = setup()
        m.register(GovernedMetric("lvl", "Reading", Aggregation.SUM, "level"))
        m.register(GovernedMetric("lvl", "Reading", Aggregation.AVG, "level", version = 2))
        assertEquals(2, m.get("lvl")!!.version)
        assertEquals(listOf(1, 2), m.versionHistory("lvl").map { it.version })
        val r = m.evaluate(s, "lvl")
        assertEquals(2, r.version)
        assertEquals(2.0, r.rows.single().value!!, 0.0)
    }

    @Test
    fun sameOrLowerVersionRejectedAndLiveUnchanged() {
        val (_, m) = setup()
        m.register(GovernedMetric("lvl", "Reading", Aggregation.SUM, "level", version = 2))
        for (v in listOf(1, 2)) {
            try {
                m.register(GovernedMetric("lvl", "Reading", Aggregation.MAX, "level", version = v))
                throw AssertionError("expected rejection for v$v")
            } catch (e: OntologyValidationException) {
                assertTrue(e.message!!.contains("higher version"))
            }
        }
        assertEquals(Aggregation.SUM, m.get("lvl")!!.aggregation)
        assertEquals(1, m.versionHistory("lvl").size)
    }
}
