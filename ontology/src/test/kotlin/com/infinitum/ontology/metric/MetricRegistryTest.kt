package com.infinitum.ontology.metric

import org.junit.Test
import org.junit.Assert.*

class MetricRegistryTest {

    @Test
    fun testRegisterAndGetMetric() {
        val metric = MetricDefinition(
            id = "active_devices",
            name = "Active Devices Count",
            description = "Total number of active devices registered in the ontology",
            targetObjectType = "device",
            computationExpression = "COUNT(device) WHERE status = 'ACTIVE'"
        )

        MetricRegistry.registerMetric(metric)
        val fetched = MetricRegistry.getMetric("active_devices")

        assertNotNull(fetched)
        assertEquals("Active Devices Count", fetched?.name)
        assertEquals("device", fetched?.targetObjectType)
    }

    @Test
    fun testUnknownIdIsNullAndReRegisterReplaces() {
        assertNull(MetricRegistry.getMetric("no_such_metric_xyz"))
        val v1 = MetricDefinition("replace_me", "A", "d", "device", "COUNT(device)")
        MetricRegistry.registerMetric(v1)
        MetricRegistry.registerMetric(v1.copy(name = "B", version = 2))
        val got = MetricRegistry.getMetric("replace_me")
        assertEquals("B", got?.name)
        assertEquals(2, got?.version)
        assertEquals(1, MetricRegistry.getAllMetrics().count { it.id == "replace_me" })
    }
}
