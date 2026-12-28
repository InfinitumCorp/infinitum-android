package com.infinitum.ontology.metric

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class MetricTypeRulesTest {
    private fun setup(): Pair<Ontology, GovernedMetricRegistry> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Item", 1,
                properties = linkedMapOf(
                    "id" to PropertyType.STRING,
                    "label" to PropertyType.STRING,
                    "flag" to PropertyType.BOOLEAN,
                    "at" to PropertyType.TIMESTAMP,
                    "n" to PropertyType.INTEGER,
                ),
            )
        )
        return o to GovernedMetricRegistry(o)
    }

    private fun rejected(m: GovernedMetricRegistry, metric: GovernedMetric) {
        try {
            m.register(metric)
            fail("expected rejection of ${metric.id}")
        } catch (e: OntologyValidationException) {
            // expected
        }
    }

    @Test
    fun sumAndAvgRejectNonNumericProperties() {
        val (_, m) = setup()
        rejected(m, GovernedMetric("s1", "Item", Aggregation.SUM, "label"))
        rejected(m, GovernedMetric("s2", "Item", Aggregation.SUM, "at"))
        rejected(m, GovernedMetric("a1", "Item", Aggregation.AVG, "flag"))
    }

    @Test
    fun minMaxRejectStringsAndBooleans() {
        val (_, m) = setup()
        rejected(m, GovernedMetric("m1", "Item", Aggregation.MIN, "label"))
        rejected(m, GovernedMetric("m2", "Item", Aggregation.MAX, "flag"))
    }

    @Test
    fun nonCountAggregationsNeedAKnownProperty() {
        val (_, m) = setup()
        rejected(m, GovernedMetric("p1", "Item", Aggregation.MAX))
        rejected(m, GovernedMetric("p2", "Item", Aggregation.COUNT_DISTINCT, "missing"))
        rejected(m, GovernedMetric("p3", "Item", Aggregation.COUNT, "n"))
    }

    @Test
    fun rejectedMetricsLeaveNoTraceAndValidOnesStillWork() {
        val (o, m) = setup()
        rejected(m, GovernedMetric("bad", "Item", Aggregation.SUM, "label"))
        assertEquals(0, m.all().size)
        m.register(GovernedMetric("latest", "Item", Aggregation.MAX, "at"))
        m.register(GovernedMetric("labels", "Item", Aggregation.COUNT_DISTINCT, "label"))
        val s = ObjectStore(o)
        s.upsert("Item", mapOf("id" to "a", "label" to "x", "at" to 10L))
        s.upsert("Item", mapOf("id" to "b", "label" to "x", "at" to 30L))
        assertEquals(30.0, m.evaluate(s, "latest").rows.single().value!!, 0.0)
        assertEquals(1.0, m.evaluate(s, "labels").rows.single().value!!, 0.0)
        assertEquals(2, m.all().size)
    }
}
