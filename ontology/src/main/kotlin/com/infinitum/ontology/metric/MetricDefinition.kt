package com.infinitum.ontology.metric

/**
 * Defines a governed metric or KPI derived from ontology objects and link traversals.
 */
data class MetricDefinition(
    val id: String,
    val name: String,
    val description: String,
    val targetObjectType: String,
    val computationExpression: String, // e.g. "COUNT(device) WHERE status = 'ACTIVE'"
    val version: Int = 1
)

object MetricRegistry {
    private val metrics = mutableMapOf<String, MetricDefinition>()

    fun registerMetric(metric: MetricDefinition) {
        metrics[metric.id] = metric
    }

    fun getMetric(id: String): MetricDefinition? = metrics[id]
    
    fun getAllMetrics(): List<MetricDefinition> = metrics.values.toList()
}
