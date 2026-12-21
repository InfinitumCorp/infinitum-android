package com.infinitum.ontology.metric

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType

enum class Aggregation {
    /** Number of matching objects ([GovernedMetric.property] must be null). */
    COUNT,
    /** Number of distinct non-null values of the property. */
    COUNT_DISTINCT,
    SUM,
    AVG,
    MIN,
    MAX;

    val needsNumeric: Boolean get() = this == SUM || this == AVG
}

/**
 * A governed KPI with exactly one canonical computation: [aggregation] of [property]
 * over objects of [objectType] that match [filter]. Unlike the free-text
 * [MetricDefinition], every part is checked against the ontology when registered.
 */
data class GovernedMetric(
    val id: String,
    val objectType: String,
    val aggregation: Aggregation,
    val property: String? = null,
    val filter: Filter? = null,
    val version: Int = 1,
    val description: String = "",
    val owner: String = "",
)

/** One group-by row. [group] maps group-by property names to their values (null = missing). */
data class MetricRow(val group: Map<String, Any?>, val value: Double?, val count: Int)

/** Result of evaluating a metric; rows are sorted by group values for deterministic output. */
data class MetricResult(val metricId: String, val version: Int, val groupBy: List<String>, val rows: List<MetricRow>)

/**
 * Registry and evaluator for [GovernedMetric]s bound to one [Ontology].
 *
 * Registration checks the object type, property, numeric-ness and filter. A metric id
 * has one live definition; replacing it needs a higher version (history kept), so two
 * different computations can never share a name. Thread-safe.
 */
class GovernedMetricRegistry(private val ontology: Ontology) {
    private val live = LinkedHashMap<String, GovernedMetric>()
    private val history = LinkedHashMap<String, MutableList<GovernedMetric>>()

    @Synchronized
    fun register(metric: GovernedMetric) {
        if (!ID.matches(metric.id)) {
            throw OntologyValidationException("Metric id '${metric.id}' must be lower_snake_case (max 64)")
        }
        validate(metric)
        val existing = live[metric.id]
        if (existing != null && metric.version <= existing.version) {
            throw OntologyValidationException(
                "Metric '${metric.id}' v${existing.version} exists; a change needs a higher version"
            )
        }
        live[metric.id] = metric
        history.getOrPut(metric.id) { mutableListOf() }.add(metric)
    }

    @Synchronized
    fun get(id: String): GovernedMetric? = live[id]

    @Synchronized
    fun all(): List<GovernedMetric> = live.values.toList()

    @Synchronized
    fun versionHistory(id: String): List<GovernedMetric> = history[id]?.toList() ?: emptyList()

    /** Evaluates [metricId] over [store], grouped by [groupBy] properties of the metric's type. */
    fun evaluate(store: ObjectStore, metricId: String, groupBy: List<String> = emptyList()): MetricResult {
        val metric = get(metricId) ?: throw OntologyValidationException("Unknown metric '$metricId'")
        return evaluateRows(metric, store.all(metric.objectType), groupBy)
    }

    /**
     * Evaluates [metricId] over [rows] only: a caller-scoped subset of the metric's type
     * (for example the rows one principal may see). The metric's own filter, group-by checks
     * and aggregation are exactly those of [evaluate]; a row of another type is refused.
     */
    fun evaluateScoped(
        metricId: String,
        groupBy: List<String> = emptyList(),
        rows: List<OntologyObject>,
    ): MetricResult {
        val metric = get(metricId) ?: throw OntologyValidationException("Unknown metric '$metricId'")
        for (r in rows) {
            if (r.typeId != metric.objectType) {
                throw OntologyValidationException("Row '${r.typeId}:${r.key}' is not a '${metric.objectType}'")
            }
        }
        return evaluateRows(metric, rows, groupBy)
    }

    private fun evaluateRows(metric: GovernedMetric, candidates: List<OntologyObject>, groupBy: List<String>): MetricResult {
        val type = ontology.getObjectType(metric.objectType)
            ?: throw OntologyValidationException("Metric '${metric.id}' refers to removed type '${metric.objectType}'")
        if (groupBy.toSet().size != groupBy.size) {
            throw OntologyValidationException("Duplicate group-by properties $groupBy")
        }
        groupBy.forEach { Filter.checkProperty(type, it) }

        val matching = candidates.filter { metric.filter?.matches(it) ?: true }
        // Keyed by canonical value so Int 1 / Long 1 / Double 1.0 share one group; the row
        // reports the first value seen for the group.
        val groups = LinkedHashMap<List<Any?>, Pair<List<Any?>, MutableList<OntologyObject>>>()
        for (o in matching) {
            val key = groupBy.map { o.properties[it] }
            groups.getOrPut(key.map(::canonical)) { key to mutableListOf() }.second.add(o)
        }
        if (groupBy.isEmpty() && groups.isEmpty()) groups[emptyList()] = emptyList<Any?>() to mutableListOf()

        val rows = groups.values.map { (key, objs) ->
            MetricRow(groupBy.zip(key).toMap(), aggregate(metric, objs), objs.size)
        }.sortedWith { a, b -> compareGroups(groupBy, a.group, b.group) }
        return MetricResult(metric.id, metric.version, groupBy, rows)
    }

    private fun aggregate(m: GovernedMetric, objs: List<OntologyObject>): Double? {
        if (m.aggregation == Aggregation.COUNT) return objs.size.toDouble()
        val raw = objs.mapNotNull { it.properties[m.property!!] }
        if (m.aggregation == Aggregation.COUNT_DISTINCT) return raw.map(::canonical).toSet().size.toDouble()
        val nums = raw.mapNotNull { Filter.numeric(it) }
        if (nums.isEmpty()) return if (m.aggregation == Aggregation.SUM) 0.0 else null
        return when (m.aggregation) {
            Aggregation.SUM -> nums.sum()
            Aggregation.AVG -> nums.sum() / nums.size
            Aggregation.MIN -> nums.min()
            Aggregation.MAX -> nums.max()
            else -> error("unreachable")
        }
    }

    private fun validate(m: GovernedMetric) {
        if (m.version < 1) throw OntologyValidationException("Metric '${m.id}' version must be >= 1")
        val type = ontology.getObjectType(m.objectType)
            ?: throw OntologyValidationException("Metric '${m.id}' refers to unknown type '${m.objectType}'")
        if (type.deprecated) {
            throw OntologyValidationException("Metric '${m.id}' refers to deprecated type '${m.objectType}'")
        }
        if (m.aggregation == Aggregation.COUNT) {
            if (m.property != null) throw OntologyValidationException("COUNT metric '${m.id}' takes no property")
        } else {
            val p = m.property ?: throw OntologyValidationException("${m.aggregation} metric '${m.id}' needs a property")
            val kind = Filter.checkProperty(type, p)
            val numeric = kind == PropertyType.INTEGER || kind == PropertyType.DOUBLE
            if (m.aggregation.needsNumeric && !numeric) {
                throw OntologyValidationException("${m.aggregation} of '${m.objectType}.$p' needs a number, not $kind")
            }
            if ((m.aggregation == Aggregation.MIN || m.aggregation == Aggregation.MAX) &&
                !(numeric || kind == PropertyType.TIMESTAMP)
            ) {
                throw OntologyValidationException("${m.aggregation} of '${m.objectType}.$p' needs a number or timestamp")
            }
        }
        m.filter?.validate(type)
    }

    private companion object {
        val ID = Regex("^[a-z][a-z0-9_]{0,63}$")

        /** Normalizes numerically equal values (Int/Long/Float/Double, -0.0) to one representation. */
        fun canonical(v: Any?): Any? {
            val d = when (v) {
                is Int -> return v.toLong()
                is Float -> v.toDouble()
                is Double -> v
                else -> return v
            }
            return if (d == Math.rint(d) && Math.abs(d) < 9.007199254740992E15) d.toLong() else d
        }

        fun compareGroups(keys: List<String>, a: Map<String, Any?>, b: Map<String, Any?>): Int {
            for (k in keys) {
                val x = a[k]
                val y = b[k]
                val c = when {
                    x == null && y == null -> 0
                    x == null -> -1
                    y == null -> 1
                    else -> Filter.compareValues(x, y) ?: x.toString().compareTo(y.toString())
                }
                if (c != 0) return c
            }
            return 0
        }
    }
}
