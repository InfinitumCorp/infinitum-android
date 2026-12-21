package com.infinitum.ontology.lineage

import com.infinitum.ontology.Filter
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.persist.Json
import java.time.Clock
import java.time.Instant

/**
 * What a lineage node stands for. Data flows SOURCE -> TRANSFORM -> OBJECT_TYPE / FIELD
 * -> METRIC -> CONSUMER. Sources have no upstream and consumers have no downstream.
 */
enum class NodeKind { SOURCE, TRANSFORM, OBJECT_TYPE, FIELD, METRIC, CONSUMER }

/**
 * One node. FIELD nodes name a property of an object type ([name] is the object type id,
 * [field] the property). Every other kind leaves [field] null.
 */
data class LineageNode(val kind: NodeKind, val name: String, val field: String? = null) {
    val key: String get() = if (this.field == null) "${kind.name}:$name" else "${kind.name}:$name.${this.field}"

    companion object {
        fun source(name: String) = LineageNode(NodeKind.SOURCE, name)
        fun transform(name: String) = LineageNode(NodeKind.TRANSFORM, name)
        fun objectType(id: String) = LineageNode(NodeKind.OBJECT_TYPE, id)
        fun field(typeId: String, property: String) = LineageNode(NodeKind.FIELD, typeId, property)
        fun metric(id: String) = LineageNode(NodeKind.METRIC, id)
        fun consumer(name: String) = LineageNode(NodeKind.CONSUMER, name)
    }
}

/** A recorded "[to] is derived from / depends on [from]" edge. Edges are never removed. */
data class LineageEdge(
    val from: LineageNode,
    val to: LineageNode,
    val recordedAt: Instant,
    val recordedBy: String,
    val note: String = "",
)

/** One downstream (or upstream) dependency found by [LineageGraph.impact]/[LineageGraph.upstream]. */
data class ImpactEntry(val node: LineageNode, val depth: Int, val path: List<LineageNode>)

data class ImpactReport(val root: LineageNode, val entries: List<ImpactEntry>) {
    val nodes: List<LineageNode> get() = entries.map { it.node }
    fun ofKind(kind: NodeKind): List<LineageNode> = entries.map { it.node }.filter { it.kind == kind }
    /** Agents and services that would see different answers if [root] changed. */
    val consumers: List<LineageNode> get() = ofKind(NodeKind.CONSUMER)
}

/**
 * Object- and field-level lineage/provenance graph, checked against the [Ontology]:
 * object-type and field nodes must exist, the graph stays acyclic, and edge direction
 * follows [NodeKind] (nothing flows into a SOURCE or out of a CONSUMER). Edges carry an
 * audit timestamp and actor and the graph is append-only.
 *
 * Impact of an OBJECT_TYPE covers everything downstream of the type and of each of its
 * fields, because a schema change to the type can break any of them.
 */
class LineageGraph(private val ontology: Ontology, private val clock: Clock = Clock.systemUTC()) {
    private val nodes = LinkedHashMap<String, LineageNode>()
    private val edges = ArrayList<LineageEdge>()
    private val out = HashMap<String, LinkedHashSet<String>>()
    private val inc = HashMap<String, LinkedHashSet<String>>()

    fun nodes(): List<LineageNode> = nodes.values.toList()
    fun edges(): List<LineageEdge> = edges.toList()
    fun contains(node: LineageNode) = nodes.containsKey(node.key)

    @Synchronized
    fun addNode(node: LineageNode): LineageNode {
        nodes[node.key]?.let { return it }
        validateNode(node)
        nodes[node.key] = node
        return node
    }

    private fun validateNode(node: LineageNode) {
        if (!NAME.matches(node.name)) throw OntologyValidationException("Invalid lineage node name '${node.name}'")
        when (node.kind) {
            NodeKind.OBJECT_TYPE -> {
                if (node.field != null) throw OntologyValidationException("OBJECT_TYPE node takes no field")
                ontology.getObjectType(node.name)
                    ?: throw OntologyValidationException("Unknown object type '${node.name}'")
            }
            NodeKind.FIELD -> {
                val f = node.field ?: throw OntologyValidationException("FIELD node needs a field")
                val type = ontology.getObjectType(node.name)
                    ?: throw OntologyValidationException("Unknown object type '${node.name}'")
                if (f !in type.properties) throw OntologyValidationException("'${node.name}' has no property '$f'")
            }
            else -> if (node.field != null) throw OntologyValidationException("${node.kind} node takes no field")
        }
    }

    /**
     * Records that [to] depends on [from]. Both nodes are added (and validated) if new.
     * Duplicate edges are ignored. Throws if the edge would create a cycle or break the
     * SOURCE/CONSUMER direction rules.
     */
    @Synchronized
    fun addEdge(from: LineageNode, to: LineageNode, recordedBy: String, note: String = ""): LineageEdge? =
        addEdgeAt(from, to, recordedBy, note, Instant.now(clock))

    private fun addEdgeAt(from: LineageNode, to: LineageNode, by: String, note: String, at: Instant): LineageEdge? {
        if (by.isBlank()) throw OntologyValidationException("Lineage edge needs an actor")
        if (from.key == to.key) throw OntologyValidationException("Lineage edge '${from.key}' points at itself")
        if (to.kind == NodeKind.SOURCE) throw OntologyValidationException("SOURCE '${to.name}' cannot have upstream")
        if (from.kind == NodeKind.CONSUMER) throw OntologyValidationException("CONSUMER '${from.name}' cannot have downstream")
        // validate both before inserting either so a rejected edge leaves no orphan node behind
        if (!nodes.containsKey(from.key)) validateNode(from)
        if (!nodes.containsKey(to.key)) validateNode(to)
        addNode(from)
        addNode(to)
        if (out[from.key]?.contains(to.key) == true) return null
        if (reaches(to.key, from.key)) {
            throw OntologyValidationException("Lineage edge ${from.key} -> ${to.key} would create a cycle")
        }
        val e = LineageEdge(nodes.getValue(from.key), nodes.getValue(to.key), at, by, note)
        edges += e
        out.getOrPut(from.key) { LinkedHashSet() } += to.key
        inc.getOrPut(to.key) { LinkedHashSet() } += from.key
        return e
    }

    private fun reaches(start: String, target: String): Boolean {
        val seen = HashSet<String>()
        val stack = ArrayDeque(listOf(start))
        while (stack.isNotEmpty()) {
            val k = stack.removeLast()
            if (k == target) return true
            if (seen.add(k)) out[k]?.let { stack.addAll(it) }
        }
        return false
    }

    /**
     * Wires a governed metric into the graph: its object type and every field it reads
     * (aggregated property and filter properties) become upstream of the metric node.
     */
    @Synchronized
    fun recordMetric(metric: GovernedMetric, recordedBy: String): LineageNode {
        val m = LineageNode.metric(metric.id)
        addEdge(LineageNode.objectType(metric.objectType), m, recordedBy, "metric v${metric.version}")
        val fields = LinkedHashSet<String>()
        metric.property?.let { fields += it }
        metric.filter?.let { collectProperties(it, fields) }
        fields.forEach { addEdge(LineageNode.field(metric.objectType, it), m, recordedBy, "metric v${metric.version}") }
        return m
    }

    /** Everything downstream of [node], breadth-first (shortest path first), up to [maxDepth] hops. */
    @Synchronized
    fun impact(node: LineageNode, maxDepth: Int = DEFAULT_DEPTH): ImpactReport {
        requireKnown(node)
        val starts = mutableListOf(node)
        if (node.kind == NodeKind.OBJECT_TYPE) {
            starts += nodes.values.filter { it.kind == NodeKind.FIELD && it.name == node.name }
        }
        return walk(node, starts, out, maxDepth)
    }

    /** Everything [node] is derived from (provenance), up to [maxDepth] hops. */
    @Synchronized
    fun upstream(node: LineageNode, maxDepth: Int = DEFAULT_DEPTH): ImpactReport {
        requireKnown(node)
        return walk(node, listOf(node), inc, maxDepth)
    }

    private fun requireKnown(node: LineageNode) {
        if (!nodes.containsKey(node.key)) throw OntologyValidationException("Unknown lineage node '${node.key}'")
    }

    private fun walk(
        root: LineageNode,
        starts: List<LineageNode>,
        adj: Map<String, Set<String>>,
        maxDepth: Int,
    ): ImpactReport {
        if (maxDepth < 1 || maxDepth > MAX_DEPTH) throw OntologyValidationException("maxDepth must be 1..$MAX_DEPTH")
        val seen = HashSet<String>(starts.map { it.key })
        val result = ArrayList<ImpactEntry>()
        var frontier = starts.map { it to (if (it.key == root.key) listOf(root) else listOf(root, it)) }
        var depth = 0
        while (frontier.isNotEmpty() && depth < maxDepth) {
            depth++
            val next = ArrayList<Pair<LineageNode, List<LineageNode>>>()
            for ((n, path) in frontier) {
                for (k in adj[n.key].orEmpty()) {
                    if (!seen.add(k)) continue
                    val child = nodes.getValue(k)
                    val p = path + child
                    result += ImpactEntry(child, depth, p)
                    next += child to p
                }
            }
            frontier = next
        }
        return ImpactReport(root, result.sortedWith(compareBy({ it.depth }, { it.node.key })))
    }

    /** Deterministic JSON (nodes then edges, in insertion order). */
    @Synchronized
    fun toJson(): String = Json.write(
        linkedMapOf(
            "format" to FORMAT,
            "nodes" to nodes.values.map { nodeMap(it) },
            "edges" to edges.map {
                linkedMapOf(
                    "from" to it.from.key, "to" to it.to.key,
                    "recordedAt" to it.recordedAt.toEpochMilli(), "recordedBy" to it.recordedBy, "note" to it.note,
                )
            },
        )
    )

    companion object {
        const val FORMAT = "infinitum.ontology.lineage/1"
        const val DEFAULT_DEPTH = 16
        const val MAX_DEPTH = 64
        private val NAME = Regex("^[A-Za-z][A-Za-z0-9_.:/-]{0,127}$")

        private fun nodeMap(n: LineageNode): Map<String, Any?> =
            linkedMapOf("kind" to n.kind.name, "name" to n.name, "field" to n.field)

        /**
         * Rebuilds a graph from [toJson] output, re-validating every node against [ontology]
         * and every edge for direction and acyclicity. Original timestamps are kept.
         */
        fun fromJson(text: String, ontology: Ontology, clock: Clock = Clock.systemUTC()): LineageGraph {
            val root = Json.parse(text) as? Map<*, *> ?: throw OntologyValidationException("Lineage JSON must be an object")
            if (root["format"] != FORMAT) throw OntologyValidationException("Unsupported lineage format '${root["format"]}'")
            val g = LineageGraph(ontology, clock)
            val byKey = HashMap<String, LineageNode>()
            for (raw in list(root["nodes"], "nodes")) {
                val m = raw as? Map<*, *> ?: throw OntologyValidationException("Lineage node must be an object")
                val kind = runCatching { NodeKind.valueOf(m["kind"] as String) }
                    .getOrElse { throw OntologyValidationException("Bad lineage node kind '${m["kind"]}'") }
                val name = m["name"] as? String ?: throw OntologyValidationException("Lineage node needs a name")
                val field = m["field"]?.let { it as? String ?: throw OntologyValidationException("Bad field on '$name'") }
                val n = g.addNode(LineageNode(kind, name, field))
                if (byKey.put(n.key, n) != null) throw OntologyValidationException("Duplicate lineage node '${n.key}'")
            }
            for (raw in list(root["edges"], "edges")) {
                val m = raw as? Map<*, *> ?: throw OntologyValidationException("Lineage edge must be an object")
                val from = byKey[m["from"]] ?: throw OntologyValidationException("Edge from unknown node '${m["from"]}'")
                val to = byKey[m["to"]] ?: throw OntologyValidationException("Edge to unknown node '${m["to"]}'")
                val at = (m["recordedAt"] as? Number)?.toLong() ?: throw OntologyValidationException("Edge needs recordedAt")
                val by = m["recordedBy"] as? String ?: throw OntologyValidationException("Edge needs recordedBy")
                val note = m["note"] as? String ?: ""
                synchronized(g) {
                    g.addEdgeAt(from, to, by, note, Instant.ofEpochMilli(at))
                        ?: throw OntologyValidationException("Duplicate lineage edge ${from.key} -> ${to.key}")
                }
            }
            return g
        }

        private fun list(v: Any?, what: String): List<*> =
            v as? List<*> ?: throw OntologyValidationException("Lineage '$what' must be an array")

        internal fun collectProperties(f: Filter, into: MutableSet<String>) {
            when (f) {
                is Filter.Eq -> into += f.property
                is Filter.Ne -> into += f.property
                is Filter.In -> into += f.property
                is Filter.Compare -> into += f.property
                is Filter.IsNull -> into += f.property
                is Filter.And -> f.parts.forEach { collectProperties(it, into) }
                is Filter.Or -> f.parts.forEach { collectProperties(it, into) }
                is Filter.Not -> collectProperties(f.inner, into)
            }
        }
    }
}
