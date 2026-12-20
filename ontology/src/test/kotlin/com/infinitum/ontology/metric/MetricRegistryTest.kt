package com.infinitum.ontology.metric

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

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
}
