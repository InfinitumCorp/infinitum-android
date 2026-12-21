package com.infinitum.ontology.query

import com.infinitum.ontology.Direction
import com.infinitum.ontology.Filter
import com.infinitum.ontology.Neighbour
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.metric.GovernedMetricRegistry
import com.infinitum.ontology.metric.MetricResult

/** Points at one object without carrying its properties. */
data class ObjectRef(val typeId: String, val key: String)

/** One sort key for [QueryEngine.search]; nulls sort first ascending, last descending. */
data class SortKey(val property: String, val descending: Boolean = false)

/**
 * A route from [origin] to [end] through the link graph. [nodes] starts at the origin and
 * ends at the target; [linkTypes] holds one link type id per hop, so `linkTypes.size` is
 * the hop count. [target] is the policy-masked object at the end of the path.
 */
data class TraversalPath(val nodes: List<ObjectRef>, val linkTypes: List<String>, val target: OntologyObject) {
    val depth: Int get() = linkTypes.size
    val origin: ObjectRef get() = nodes.first()
    val end: ObjectRef get() = nodes.last()
}

/**
 * Read/query surface over an [ActionExecutor]'s store for people and AI agents.
 *
 * Every method is policy-aware: the caller must be allowed to read the type, rows outside
 * the caller's ABAC scope are invisible, columns hidden from the caller are masked (and
 * cannot be used to filter, sort, group or compute a metric, since that would leak them),
 * and graph traversal never walks through or returns an object the caller cannot see.
 *
 * - [search]: filtered, sorted, paged object search.
 * - [neighbours]: one-hop links.
 * - [traverse]: breadth-first multi-hop reachability with a depth limit (shortest path per object).
 * - [findPaths]: simple paths between two objects, capped.
 * - [aggregate]: a governed metric grouped by visible properties over visible rows only.
 *
 * Deterministic: results depend only on stored state (insertion-ordered links, sorted rows).
 */
class QueryEngine(
    private val executor: ActionExecutor,
    private val metrics: GovernedMetricRegistry,
) {
    private val store get() = executor.store

    /** Objects of [typeId] matching [filter] that [principal] may see, sorted and paged. */
    fun search(
        principal: Principal,
        typeId: String,
        filter: Filter? = null,
        orderBy: List<SortKey> = emptyList(),
        limit: Int? = null,
        offset: Int = 0,
    ): List<OntologyObject> {
        val type = store.ontology.getObjectType(typeId)
            ?: throw OntologyValidationException("Unknown object type '$typeId'")
        if (offset < 0) throw OntologyValidationException("offset must be >= 0")
        if (limit != null && (limit < 1 || limit > MAX_LIMIT)) {
            throw OntologyValidationException("limit must be between 1 and $MAX_LIMIT")
        }
        if (orderBy.map { it.property }.toSet().size != orderBy.size) {
            throw OntologyValidationException("Duplicate sort properties ${orderBy.map { it.property }}")
        }
        val hidden = hiddenColumns(principal, typeId)
        for (key in orderBy) {
            Filter.checkProperty(type, key.property)
            if (key.property in hidden) {
                throw SecurityException("sort uses a column hidden from '${principal.id}'")
            }
        }
        // executor.read validates the filter, refuses filters on hidden columns, applies the
        // row rule and masks restricted columns.
        val visible = executor.read(principal, typeId, filter)
        val ordered = if (orderBy.isEmpty()) visible else visible.sortedWith(sortComparator(orderBy))
        val afterOffset = ordered.drop(offset)
        return if (limit == null) afterOffset else afterOffset.take(limit)
    }

    /** One object as [principal] may see it, or null when it does not exist or is out of scope. */
    fun getObject(principal: Principal, typeId: String, key: String): OntologyObject? {
        requireReadable(principal, typeId)
        return store.get(typeId, key)?.let { executor.policy.mask(principal, it) }
    }

    /**
     * Objects one hop from ([typeId], [key]) that [principal] may see. Returns an empty list
     * when the origin does not exist or is outside the caller's scope.
     */
    fun neighbours(
        principal: Principal,
        typeId: String,
        key: String,
        linkTypeId: String? = null,
        direction: Direction = Direction.BOTH,
    ): List<Neighbour> {
        requireReadable(principal, typeId)
        checkLinkType(linkTypeId)
        val origin = store.get(typeId, key) ?: return emptyList()
        if (executor.policy.mask(principal, origin) == null) return emptyList()
        return store.neighbours(typeId, key, direction, linkTypeId)
            .mapNotNull { nb -> executor.policy.mask(principal, nb.obj)?.let { Neighbour(it, nb.linkTypeId, nb.outgoing) } }
    }

    /**
     * Breadth-first traversal from ([typeId], [key]) up to [maxDepth] hops (1..[MAX_DEPTH]).
     * Each reachable object appears once, with its shortest route; [targetType] restricts
     * which reached objects are reported (intermediate nodes may be of any visible type).
     * Cycles and self-links never loop. Sorted by depth, then type, then key.
     */
    fun traverse(
        principal: Principal,
        typeId: String,
        key: String,
        maxDepth: Int,
        linkTypeId: String? = null,
        direction: Direction = Direction.BOTH,
        targetType: String? = null,
    ): List<TraversalPath> {
        checkDepth(maxDepth)
        requireReadable(principal, typeId)
        checkLinkType(linkTypeId)
        if (targetType != null && store.ontology.getObjectType(targetType) == null) {
            throw OntologyValidationException("Unknown object type '$targetType'")
        }
        val root = store.get(typeId, key) ?: return emptyList()
        if (executor.policy.mask(principal, root) == null) return emptyList()

        val rootRef = ObjectRef(typeId, key)
        val visited = LinkedHashSet<ObjectRef>().apply { add(rootRef) }
        val queue = ArrayDeque<Triple<ObjectRef, List<ObjectRef>, List<String>>>()
        queue.add(Triple(rootRef, listOf(rootRef), emptyList()))
        val out = ArrayList<TraversalPath>()
        while (queue.isNotEmpty()) {
            val (ref, nodes, links) = queue.removeFirst()
            if (links.size >= maxDepth) continue
            for (nb in neighbours(principal, ref.typeId, ref.key, linkTypeId, direction)) {
                val next = ObjectRef(nb.obj.typeId, nb.obj.key)
                if (!visited.add(next)) continue
                val nextNodes = nodes + next
                val nextLinks = links + nb.linkTypeId
                if (targetType == null || next.typeId == targetType) {
                    out.add(TraversalPath(nextNodes, nextLinks, nb.obj))
                }
                queue.add(Triple(next, nextNodes, nextLinks))
            }
        }
        return out.sortedWith(compareBy({ it.depth }, { it.end.typeId }, { it.end.key }))
    }

    /**
     * All simple paths (no repeated object) from [origin] to [end] of at most [maxDepth] hops,
     * at most [maxPaths] (1..[MAX_PATHS]) results, in link insertion order. A zero-hop path
     * (from == to) is never returned.
     */
    fun findPaths(
        principal: Principal,
        from: ObjectRef,
        to: ObjectRef,
        maxDepth: Int,
        linkTypeId: String? = null,
        direction: Direction = Direction.BOTH,
        maxPaths: Int = 16,
    ): List<TraversalPath> {
        checkDepth(maxDepth)
        if (maxPaths < 1 || maxPaths > MAX_PATHS) {
            throw OntologyValidationException("maxPaths must be between 1 and $MAX_PATHS")
        }
        requireReadable(principal, from.typeId)
        checkLinkType(linkTypeId)
        if (store.ontology.getObjectType(to.typeId) == null) {
            throw OntologyValidationException("Unknown object type '${to.typeId}'")
        }
        val root = store.get(from.typeId, from.key) ?: return emptyList()
        if (executor.policy.mask(principal, root) == null) return emptyList()

        val out = ArrayList<TraversalPath>()
        val nodes = ArrayList<ObjectRef>().apply { add(from) }
        val links = ArrayList<String>()
        val onPath = LinkedHashSet<ObjectRef>().apply { add(from) }

        fun dfs(ref: ObjectRef, obj: OntologyObject) {
            if (out.size >= maxPaths) return
            if (ref == to && links.isNotEmpty()) {
                out.add(TraversalPath(nodes.toList(), links.toList(), obj))
                return
            }
            if (links.size >= maxDepth) return
            for (nb in neighbours(principal, ref.typeId, ref.key, linkTypeId, direction)) {
                val next = ObjectRef(nb.obj.typeId, nb.obj.key)
                if (!onPath.add(next)) continue
                nodes.add(next)
                links.add(nb.linkTypeId)
                dfs(next, nb.obj)
                links.removeAt(links.size - 1)
                nodes.removeAt(nodes.size - 1)
                onPath.remove(next)
                if (out.size >= maxPaths) return
            }
        }
        dfs(from, root)
        return out
    }

    /**
     * Evaluates governed metric [metricId], grouped by [groupBy], over the rows of the
     * metric's type that [principal] may see. The metric's property, filter fields and
     * group-by fields must all be columns the caller may read, or the call is refused.
     */
    fun aggregate(principal: Principal, metricId: String, groupBy: List<String> = emptyList()): MetricResult {
        val metric = metrics.get(metricId) ?: throw OntologyValidationException("Unknown metric '$metricId'")
        val typeId = metric.objectType
        requireReadable(principal, typeId)
        val type = store.ontology.getObjectType(typeId)
            ?: throw OntologyValidationException("Metric '$metricId' refers to removed type '$typeId'")
        if (groupBy.toSet().size != groupBy.size) {
            throw OntologyValidationException("Duplicate group-by properties $groupBy")
        }
        groupBy.forEach { Filter.checkProperty(type, it) }
        val hidden = hiddenColumns(principal, typeId)
        val used = groupBy.toSet() + listOfNotNull(metric.property) + filterProperties(metric.filter)
        val blocked = used.filter { it in hidden }
        if (blocked.isNotEmpty()) {
            throw SecurityException("metric '$metricId' uses columns hidden from '${principal.id}': $blocked")
        }
        val visible = store.all(typeId).filter { executor.policy.checkRow(principal, typeId, it.properties).allowed }
        return metrics.evaluateScoped(metricId, groupBy, visible)
    }

    private fun requireReadable(principal: Principal, typeId: String) {
        if (store.ontology.getObjectType(typeId) == null) {
            throw OntologyValidationException("Unknown object type '$typeId'")
        }
        val d = executor.policy.checkTypeRead(principal, typeId)
        if (!d.allowed) throw SecurityException(d.reason ?: "'${principal.id}' may not read '$typeId'")
    }

    private fun checkLinkType(linkTypeId: String?) {
        if (linkTypeId != null && store.ontology.getLinkType(linkTypeId) == null) {
            throw OntologyValidationException("Unknown link type '$linkTypeId'")
        }
    }

    private fun checkDepth(maxDepth: Int) {
        if (maxDepth < 1 || maxDepth > MAX_DEPTH) {
            throw OntologyValidationException("depth must be between 1 and $MAX_DEPTH")
        }
    }

    /** Columns of [typeId] that [principal] may not read (they are masked on read). */
    private fun hiddenColumns(principal: Principal, typeId: String): Set<String> =
        executor.policy.policyFor(typeId)?.columnRoles
            ?.filter { (_, roles) -> principal.roles.none { it in roles } }?.keys ?: emptySet()

    private fun filterProperties(f: Filter?): Set<String> = when (f) {
        null -> emptySet()
        is Filter.Eq -> setOf(f.property)
        is Filter.Ne -> setOf(f.property)
        is Filter.In -> setOf(f.property)
        is Filter.Compare -> setOf(f.property)
        is Filter.IsNull -> setOf(f.property)
        is Filter.And -> f.parts.flatMap { filterProperties(it) }.toSet()
        is Filter.Or -> f.parts.flatMap { filterProperties(it) }.toSet()
        is Filter.Not -> filterProperties(f.inner)
    }

    private fun sortComparator(keys: List<SortKey>): Comparator<OntologyObject> = Comparator { a, b ->
        for (k in keys) {
            val c = compareNullable(a.properties[k.property], b.properties[k.property])
            if (c != 0) return@Comparator if (k.descending) -c else c
        }
        0
    }

    /** Nulls first ascending (so last descending); equal or incomparable values tie. */
    private fun compareNullable(a: Any?, b: Any?): Int = when {
        a == null && b == null -> 0
        a == null -> -1
        b == null -> 1
        else -> Filter.compareValues(a, b) ?: a.toString().compareTo(b.toString())
    }

    companion object {
        const val MAX_DEPTH = 16
        const val MAX_PATHS = 64
        const val MAX_LIMIT = 1000
    }
}
