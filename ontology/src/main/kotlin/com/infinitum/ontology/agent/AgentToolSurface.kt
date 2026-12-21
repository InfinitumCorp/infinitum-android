package com.infinitum.ontology.agent

import com.infinitum.ontology.Direction
import com.infinitum.ontology.Filter
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRequest
import com.infinitum.ontology.action.ActionResult
import com.infinitum.ontology.action.PlannedChange
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.lineage.ImpactReport
import com.infinitum.ontology.lineage.LineageGraph
import com.infinitum.ontology.lineage.LineageNode
import com.infinitum.ontology.lineage.NodeKind
import com.infinitum.ontology.metric.GovernedMetricRegistry
import com.infinitum.ontology.persist.Json
import com.infinitum.ontology.query.ObjectRef
import com.infinitum.ontology.query.QueryEngine
import com.infinitum.ontology.query.SortKey
import com.infinitum.ontology.query.TraversalPath
import java.time.Instant

/** An MCP-style tool: a name, a description and a JSON-Schema for its arguments. */
data class ToolDescriptor(val name: String, val description: String, val inputSchema: Map<String, Any?>) {
    fun toMap(): Map<String, Any?> =
        linkedMapOf("name" to name, "description" to description, "inputSchema" to inputSchema)
}

/** Outcome of a tool call. [json] is always a JSON document; on error it is `{"error":{code,message}}`. */
data class ToolResult(val isError: Boolean, val json: String)

/**
 * Tool surface that lets AI agents read and change the ontology without guessing where
 * data lives or how a metric is computed. Tools are described MCP-style
 * ([tools], [handleRpc] `tools/list`) and called by name with JSON arguments
 * ([call], [handleRpc] `tools/call`, JSON-RPC 2.0).
 *
 * Security model:
 * - The [Principal] is supplied by the host after authentication; it is never read from
 *   the request, so an agent cannot claim another identity or role.
 * - Every tool goes through [QueryEngine] / [ActionExecutor], so RBAC, row (ABAC) and
 *   column policies and the hash-chained audit log apply exactly as for in-process calls.
 * - `ontology_action_run` is a dry run unless the caller passes `"dryRun": false`.
 * - Catalogue and lineage output only mentions types the caller may read.
 * - Requests are size-capped, filters are depth-capped, and unexpected failures return a
 *   generic `internal` error with no stack trace or internal state.
 */
class AgentToolSurface(
    private val executor: ActionExecutor,
    private val query: QueryEngine,
    private val metrics: GovernedMetricRegistry,
    private val lineage: LineageGraph? = null,
) {
    private val store get() = executor.store

    fun tools(): List<ToolDescriptor> = TOOLS

    /** Calls tool [name] with already parsed [arguments]. Never throws for caller mistakes. */
    fun call(principal: Principal, name: String, arguments: Map<String, Any?>): ToolResult = try {
        val out: Any? = when (name) {
            "ontology_describe" -> describe(principal)
            "ontology_search" -> search(principal, arguments)
            "ontology_get" -> get(principal, arguments)
            "ontology_neighbours" -> neighbours(principal, arguments)
            "ontology_traverse" -> traverse(principal, arguments)
            "ontology_paths" -> paths(principal, arguments)
            "ontology_aggregate" -> aggregate(principal, arguments)
            "ontology_action_run" -> runAction(principal, arguments)
            "ontology_lineage" -> lineageTool(principal, arguments)
            else -> throw OntologyValidationException("unknown tool '$name'")
        }
        ToolResult(false, Json.write(out))
    } catch (e: OntologyValidationException) {
        error("invalid", e.message)
    } catch (e: SecurityException) {
        error("denied", e.message)
    } catch (e: Json.ParseException) {
        error("invalid", e.message)
    } catch (e: Exception) {
        error("internal", "internal error")
    }

    /** Calls tool [name] with [argumentsJson], a JSON object (empty string means no arguments). */
    fun callJson(principal: Principal, name: String, argumentsJson: String): ToolResult {
        if (argumentsJson.length > MAX_REQUEST_CHARS) return error("invalid", "request too large")
        val args = try {
            if (argumentsJson.isBlank()) emptyMap() else obj(Json.parse(argumentsJson), "arguments")
        } catch (e: Json.ParseException) {
            return error("invalid", "bad JSON: ${e.message}")
        } catch (e: OntologyValidationException) {
            return error("invalid", e.message)
        }
        return call(principal, name, args)
    }

    /**
     * JSON-RPC 2.0 entry point supporting `initialize`, `tools/list` and `tools/call`
     * (params: `name`, `arguments`). Returns the JSON response text.
     */
    fun handleRpc(principal: Principal, requestJson: String): String {
        if (requestJson.length > MAX_REQUEST_CHARS) return rpcError(null, -32600, "request too large")
        val req = try {
            Json.parse(requestJson) as? Map<*, *> ?: return rpcError(null, -32600, "request must be an object")
        } catch (e: Json.ParseException) {
            return rpcError(null, -32700, "parse error")
        }
        val id = req["id"].takeIf { it == null || it is String || it is Long }
        if (req["jsonrpc"] != "2.0") return rpcError(id, -32600, "jsonrpc must be \"2.0\"")
        val params = req["params"] as? Map<*, *> ?: emptyMap<String, Any?>()
        return when (val method = req["method"]) {
            "initialize" -> rpcResult(
                id,
                linkedMapOf(
                    "protocolVersion" to PROTOCOL_VERSION,
                    "capabilities" to linkedMapOf("tools" to linkedMapOf<String, Any?>()),
                    "serverInfo" to linkedMapOf("name" to "infinitum-ontology", "version" to "1"),
                ),
            )
            "tools/list" -> rpcResult(id, linkedMapOf("tools" to tools().map { it.toMap() }))
            "tools/call" -> {
                val name = params["name"] as? String ?: return rpcError(id, -32602, "params.name must be a string")
                val rawArgs = params["arguments"]
                if (rawArgs != null && rawArgs !is Map<*, *>) return rpcError(id, -32602, "params.arguments must be an object")
                @Suppress("UNCHECKED_CAST")
                val r = call(principal, name, (rawArgs as Map<String, Any?>?) ?: emptyMap())
                rpcResult(
                    id,
                    linkedMapOf(
                        "content" to listOf(linkedMapOf("type" to "text", "text" to r.json)),
                        "isError" to r.isError,
                    ),
                )
            }
            else -> rpcError(id, -32601, "method not found: ${(method as? String)?.take(64)}")
        }
    }

    // ---- tools ----

    private fun describe(p: Principal): Any {
        val ontology = store.ontology
        val readable = ontology.objectTypes().filter { executor.policy.checkTypeRead(p, it.id).allowed }
        val ids = readable.map { it.id }.toSet()
        return linkedMapOf(
            "objectTypes" to readable.map { t ->
                val hidden = hidden(p, t.id)
                linkedMapOf(
                    "id" to t.id, "version" to t.version, "primaryKey" to t.primaryKey,
                    "description" to t.description, "deprecated" to t.deprecated,
                    "properties" to LinkedHashMap<String, Any?>().also { m ->
                        t.properties.filterKeys { it !in hidden }.forEach { (k, v) -> m[k] = v.name }
                    },
                    "required" to t.requiredProperties.filter { it !in hidden }.sorted(),
                )
            },
            "linkTypes" to ontology.linkTypes().filter { it.sourceTypeId in ids && it.targetTypeId in ids }.map {
                linkedMapOf(
                    "id" to it.id, "source" to it.sourceTypeId, "target" to it.targetTypeId,
                    "cardinality" to it.cardinality.name, "bidirectional" to it.isBidirectional,
                )
            },
            "metrics" to metrics.all().filter { it.objectType in ids }.map { m ->
                val hid = hidden(p, m.objectType)
                linkedMapOf(
                    "id" to m.id, "version" to m.version, "objectType" to m.objectType,
                    "aggregation" to m.aggregation.name, "description" to m.description,
                    "usable" to ((listOfNotNull(m.property) + props(m.filter)).none { it in hid }),
                )
            },
            "actions" to executor.actions.all()
                .filter { a -> a.objectTypeId in ids && p.roles.any { it in a.allowedRoles } }.map { a ->
                    linkedMapOf(
                        "id" to a.id, "version" to a.version, "kind" to a.kind.name, "objectType" to a.objectTypeId,
                        "linkType" to a.linkTypeId, "description" to a.description,
                        "parameters" to a.parameters.map {
                            linkedMapOf("name" to it.name, "type" to it.type.name, "required" to it.required)
                        },
                    )
                },
        )
    }

    private fun search(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "type", "filter", "orderBy", "limit", "offset")
        val order = (a["orderBy"]?.let { list(it, "orderBy") } ?: emptyList()).map {
            val m = obj(it, "orderBy item")
            allow(m, "property", "descending")
            SortKey(str(m, "property"), m["descending"]?.let { d -> bool(d, "descending") } ?: false)
        }
        val found = query.search(
            p, str(a, "type"), a["filter"]?.let { filter(it, 0) }, order,
            a["limit"]?.let { int(it, "limit") }, a["offset"]?.let { int(it, "offset") } ?: 0,
        )
        return linkedMapOf("count" to found.size, "objects" to found.map(::objJson))
    }

    private fun get(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "type", "key")
        val o = query.getObject(p, str(a, "type"), str(a, "key"))
        return linkedMapOf("object" to o?.let(::objJson))
    }

    private fun neighbours(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "type", "key", "linkType", "direction")
        val found = query.neighbours(
            p, str(a, "type"), str(a, "key"), optStr(a, "linkType"), direction(a),
        )
        return linkedMapOf(
            "count" to found.size,
            "neighbours" to found.map {
                linkedMapOf("linkType" to it.linkTypeId, "outgoing" to it.outgoing, "object" to objJson(it.obj))
            },
        )
    }

    private fun traverse(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "type", "key", "maxDepth", "linkType", "direction", "targetType")
        val found = query.traverse(
            p, str(a, "type"), str(a, "key"), int(a["maxDepth"] ?: throw missing("maxDepth"), "maxDepth"),
            optStr(a, "linkType"), direction(a), optStr(a, "targetType"),
        )
        return linkedMapOf("count" to found.size, "paths" to found.map(::pathJson))
    }

    private fun paths(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "from", "to", "maxDepth", "linkType", "direction", "maxPaths")
        val found = query.findPaths(
            p, ref(a["from"], "from"), ref(a["to"], "to"),
            int(a["maxDepth"] ?: throw missing("maxDepth"), "maxDepth"),
            optStr(a, "linkType"), direction(a), a["maxPaths"]?.let { int(it, "maxPaths") } ?: 16,
        )
        return linkedMapOf("count" to found.size, "paths" to found.map(::pathJson))
    }

    private fun aggregate(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "metric", "groupBy")
        val groupBy = (a["groupBy"]?.let { list(it, "groupBy") } ?: emptyList()).map { it as? String ?: throw bad("groupBy items must be strings") }
        val r = query.aggregate(p, str(a, "metric"), groupBy)
        return linkedMapOf(
            "metric" to r.metricId, "version" to r.version, "groupBy" to r.groupBy,
            "rows" to r.rows.map { linkedMapOf("group" to wire(it.group), "value" to it.value, "count" to it.count) },
        )
    }

    private fun runAction(p: Principal, a: Map<String, Any?>): Any {
        allow(a, "action", "target", "linkTarget", "params", "dryRun")
        val params = a["params"]?.let { obj(it, "params") } ?: emptyMap()
        // Safe by default: nothing is written unless the agent explicitly asks to commit.
        val dryRun = a["dryRun"]?.let { bool(it, "dryRun") } ?: true
        val r = executor.execute(
            p, ActionRequest(str(a, "action"), optStr(a, "target"), optStr(a, "linkTarget"), params, dryRun),
        )
        return actionJson(p, r)
    }

    private fun lineageTool(p: Principal, a: Map<String, Any?>): Any {
        val g = lineage ?: throw OntologyValidationException("lineage is not enabled")
        allow(a, "node", "direction", "maxDepth")
        val n = obj(a["node"] ?: throw missing("node"), "node")
        allow(n, "kind", "name", "field")
        val kind = try {
            NodeKind.valueOf(str(n, "kind").uppercase())
        } catch (e: IllegalArgumentException) {
            throw bad("node.kind must be one of ${NodeKind.values().joinToString()}")
        }
        val node = LineageNode(kind, str(n, "name"), optStr(n, "field"))
        if (!visible(p, node)) throw SecurityException("'${p.id}' may not see lineage of this node")
        val depth = a["maxDepth"]?.let { int(it, "maxDepth") } ?: 8
        val dir = optStr(a, "direction") ?: "downstream"
        val report: ImpactReport = when (dir) {
            "downstream" -> g.impact(node, depth)
            "upstream" -> g.upstream(node, depth)
            else -> throw bad("direction must be downstream or upstream")
        }
        val shown = report.entries.filter { e -> e.path.all { visible(p, it) } }
        return linkedMapOf(
            "root" to nodeJson(node), "direction" to dir,
            "entries" to shown.map {
                linkedMapOf("node" to nodeJson(it.node), "depth" to it.depth, "path" to it.path.map(::nodeJson))
            },
        )
    }

    // ---- helpers: visibility ----

    private fun hidden(p: Principal, typeId: String): Set<String> =
        executor.policy.policyFor(typeId)?.columnRoles
            ?.filter { (_, roles) -> p.roles.none { it in roles } }?.keys ?: emptySet()

    private fun readable(p: Principal, typeId: String) = executor.policy.checkTypeRead(p, typeId).allowed

    private fun visible(p: Principal, n: LineageNode): Boolean = when (n.kind) {
        NodeKind.OBJECT_TYPE -> readable(p, n.name)
        NodeKind.FIELD -> readable(p, n.name) && n.field !in hidden(p, n.name)
        NodeKind.METRIC -> metrics.get(n.name)?.let { readable(p, it.objectType) } ?: false
        else -> true
    }

    private fun props(f: Filter?): Set<String> = when (f) {
        null -> emptySet()
        is Filter.Eq -> setOf(f.property)
        is Filter.Ne -> setOf(f.property)
        is Filter.In -> setOf(f.property)
        is Filter.Compare -> setOf(f.property)
        is Filter.IsNull -> setOf(f.property)
        is Filter.And -> f.parts.flatMap { props(it) }.toSet()
        is Filter.Or -> f.parts.flatMap { props(it) }.toSet()
        is Filter.Not -> props(f.inner)
    }

    // ---- helpers: output ----

    private fun objJson(o: OntologyObject): Map<String, Any?> = linkedMapOf(
        "type" to o.typeId, "key" to o.key, "typeVersion" to o.typeVersion,
        "properties" to wire(o.properties), "updatedAt" to o.updatedAt.toEpochMilli(),
    )

    private fun pathJson(t: TraversalPath): Map<String, Any?> = linkedMapOf(
        "depth" to t.depth,
        "nodes" to t.nodes.map { linkedMapOf("type" to it.typeId, "key" to it.key) },
        "linkTypes" to t.linkTypes,
        "target" to objJson(t.target),
    )

    private fun nodeJson(n: LineageNode): Map<String, Any?> =
        linkedMapOf("kind" to n.kind.name, "name" to n.name, "field" to n.field)

    private fun actionJson(p: Principal, r: ActionResult): Map<String, Any?> = linkedMapOf(
        "status" to r.status.name, "ok" to r.ok, "reason" to r.reason,
        "plan" to r.plan?.let { planJson(p, it) },
        "audit" to linkedMapOf("seq" to r.audit.seq, "hash" to r.audit.hash),
    )

    /** The plan with hidden columns removed, so a dry run cannot reveal what a read would hide. */
    private fun planJson(p: Principal, c: PlannedChange): Map<String, Any?> {
        val version = store.ontology.getObjectType(c.typeId)?.version ?: 0
        fun view(m: Map<String, Any?>?): Any? = m?.let {
            executor.policy.mask(p, OntologyObject(c.typeId, c.key, version, it, Instant.EPOCH))?.properties?.let(::wire)
        }
        return linkedMapOf(
            "kind" to c.kind.name, "type" to c.typeId, "key" to c.key,
            "before" to view(c.before), "after" to view(c.after),
            "changed" to c.changedProperties.filter { it !in hidden(p, c.typeId) }.sorted(),
            "linkType" to c.linkTypeId, "linkTarget" to c.linkTarget,
        )
    }

    /** Timestamps go over the wire as epoch milliseconds, the same form the audit log uses. */
    private fun wire(m: Map<String, Any?>): Map<String, Any?> =
        m.mapValuesTo(LinkedHashMap()) { (_, v) -> if (v is Instant) v.toEpochMilli() else v }

    private fun error(code: String, message: String?): ToolResult =
        ToolResult(true, Json.write(linkedMapOf("error" to linkedMapOf("code" to code, "message" to (message ?: code)))))

    private fun rpcResult(id: Any?, result: Any?) =
        Json.write(linkedMapOf("jsonrpc" to "2.0", "id" to id, "result" to result))

    private fun rpcError(id: Any?, code: Int, msg: String) =
        Json.write(linkedMapOf("jsonrpc" to "2.0", "id" to id, "error" to linkedMapOf("code" to code, "message" to msg)))

    // ---- helpers: input ----

    private fun bad(msg: String) = OntologyValidationException(msg)
    private fun missing(name: String) = bad("missing argument '$name'")

    private fun allow(m: Map<*, *>, vararg names: String) {
        val extra = m.keys.filter { it !in names }
        if (extra.isNotEmpty()) throw bad("unknown arguments ${extra.map { it.toString().take(32) }}")
    }

    @Suppress("UNCHECKED_CAST")
    private fun obj(v: Any?, what: String): Map<String, Any?> =
        v as? Map<String, Any?> ?: throw bad("$what must be an object")

    private fun list(v: Any?, what: String): List<Any?> = v as? List<Any?> ?: throw bad("$what must be an array")
    private fun str(m: Map<String, Any?>, k: String): String =
        m[k] as? String ?: throw bad("'$k' must be a string")

    private fun optStr(m: Map<String, Any?>, k: String): String? =
        m[k]?.let { it as? String ?: throw bad("'$k' must be a string") }

    private fun bool(v: Any, what: String): Boolean = v as? Boolean ?: throw bad("$what must be true or false")
    private fun int(v: Any, what: String): Int {
        val l = v as? Long ?: throw bad("$what must be an integer")
        if (l < Int.MIN_VALUE || l > Int.MAX_VALUE) throw bad("$what is out of range")
        return l.toInt()
    }

    private fun ref(v: Any?, what: String): ObjectRef {
        val m = obj(v ?: throw missing(what), what)
        allow(m, "type", "key")
        return ObjectRef(str(m, "type"), str(m, "key"))
    }

    private fun direction(a: Map<String, Any?>): Direction = when (optStr(a, "direction")) {
        null, "both" -> Direction.BOTH
        "outgoing" -> Direction.OUTGOING
        "incoming" -> Direction.INCOMING
        else -> throw bad("direction must be outgoing, incoming or both")
    }

    /**
     * Parses a filter document: `{"op":"eq|ne|gt|gte|lt|lte","property":..,"value":..}`,
     * `{"op":"in","property":..,"values":[..]}`, `{"op":"isNull","property":..}`,
     * `{"op":"and|or","parts":[..]}`, `{"op":"not","filter":{..}}`.
     */
    private fun filter(v: Any?, depth: Int): Filter {
        if (depth > MAX_FILTER_DEPTH) throw bad("filter nested deeper than $MAX_FILTER_DEPTH")
        val m = obj(v, "filter")
        fun value(): Any = m["value"] ?: throw bad("filter needs a non-null 'value'")
        return when (val op = str(m, "op")) {
            "eq" -> Filter.Eq(str(m, "property"), value())
            "ne" -> Filter.Ne(str(m, "property"), value())
            "gt" -> Filter.Compare(str(m, "property"), Filter.Op.GT, value())
            "gte" -> Filter.Compare(str(m, "property"), Filter.Op.GTE, value())
            "lt" -> Filter.Compare(str(m, "property"), Filter.Op.LT, value())
            "lte" -> Filter.Compare(str(m, "property"), Filter.Op.LTE, value())
            "in" -> Filter.In(
                str(m, "property"),
                list(m["values"], "values").map { it ?: throw bad("'values' must not contain null") }.toSet(),
            )
            "isNull" -> Filter.IsNull(str(m, "property"))
            "and", "or" -> {
                val parts = list(m["parts"], "parts")
                if (parts.size > MAX_FILTER_PARTS) throw bad("filter has more than $MAX_FILTER_PARTS parts")
                val fs = parts.map { filter(it, depth + 1) }
                if (op == "and") Filter.And(fs) else Filter.Or(fs)
            }
            "not" -> Filter.Not(filter(m["filter"], depth + 1))
            else -> throw bad("unknown filter op '${op.take(32)}'")
        }
    }

    companion object {
        const val MAX_REQUEST_CHARS = 256 * 1024
        const val MAX_FILTER_DEPTH = 16
        const val MAX_FILTER_PARTS = 64
        const val PROTOCOL_VERSION = "2024-11-05"

        private fun schema(props: Map<String, Any?>, required: List<String> = emptyList()): Map<String, Any?> =
            linkedMapOf(
                "type" to "object", "properties" to props, "required" to required,
                "additionalProperties" to false,
            )

        private fun t(desc: String) = linkedMapOf("type" to "string", "description" to desc)
        private fun n(desc: String) = linkedMapOf("type" to "integer", "description" to desc)
        private val FILTER = linkedMapOf(
            "type" to "object",
            "description" to "Filter: {op: eq|ne|gt|gte|lt|lte|in|isNull|and|or|not, property, value|values|parts|filter}",
        )
        private val DIRECTION = linkedMapOf("type" to "string", "enum" to listOf("outgoing", "incoming", "both"))
        private val REF = linkedMapOf(
            "type" to "object",
            "properties" to linkedMapOf("type" to t("object type id"), "key" to t("primary key")),
            "required" to listOf("type", "key"),
        )

        val TOOLS: List<ToolDescriptor> = listOf(
            ToolDescriptor(
                "ontology_describe",
                "List the object types, link types, governed metrics and actions you may use. Call this first instead of guessing names.",
                schema(emptyMap()),
            ),
            ToolDescriptor(
                "ontology_search",
                "Search objects of one type with a typed filter, sort and paging. Only rows and columns you may see are returned.",
                schema(
                    linkedMapOf(
                        "type" to t("object type id"), "filter" to FILTER,
                        "orderBy" to linkedMapOf(
                            "type" to "array",
                            "items" to linkedMapOf(
                                "type" to "object",
                                "properties" to linkedMapOf("property" to t("property"), "descending" to linkedMapOf("type" to "boolean")),
                                "required" to listOf("property"),
                            ),
                        ),
                        "limit" to n("1..1000"), "offset" to n(">= 0"),
                    ),
                    listOf("type"),
                ),
            ),
            ToolDescriptor(
                "ontology_get", "Fetch one object by primary key (null if missing or out of scope).",
                schema(linkedMapOf("type" to t("object type id"), "key" to t("primary key")), listOf("type", "key")),
            ),
            ToolDescriptor(
                "ontology_neighbours", "Objects linked one hop from an object.",
                schema(
                    linkedMapOf(
                        "type" to t("object type id"), "key" to t("primary key"),
                        "linkType" to t("restrict to one link type"), "direction" to DIRECTION,
                    ),
                    listOf("type", "key"),
                ),
            ),
            ToolDescriptor(
                "ontology_traverse", "Multi-hop breadth-first traversal with a depth limit (1..16); shortest path per object.",
                schema(
                    linkedMapOf(
                        "type" to t("object type id"), "key" to t("primary key"), "maxDepth" to n("1..16"),
                        "linkType" to t("restrict to one link type"), "direction" to DIRECTION,
                        "targetType" to t("only report objects of this type"),
                    ),
                    listOf("type", "key", "maxDepth"),
                ),
            ),
            ToolDescriptor(
                "ontology_paths", "Simple paths between two objects (depth 1..16, at most maxPaths 1..64).",
                schema(
                    linkedMapOf(
                        "from" to REF, "to" to REF, "maxDepth" to n("1..16"), "maxPaths" to n("1..64"),
                        "linkType" to t("restrict to one link type"), "direction" to DIRECTION,
                    ),
                    listOf("from", "to", "maxDepth"),
                ),
            ),
            ToolDescriptor(
                "ontology_aggregate",
                "Evaluate a governed metric, optionally grouped. Use the metric's canonical definition; do not recompute it yourself.",
                schema(
                    linkedMapOf(
                        "metric" to t("metric id from ontology_describe"),
                        "groupBy" to linkedMapOf("type" to "array", "items" to linkedMapOf("type" to "string")),
                    ),
                    listOf("metric"),
                ),
            ),
            ToolDescriptor(
                "ontology_action_run",
                "Run a governed action. Defaults to a dry run that returns the planned change without writing; pass dryRun=false to commit. Every call is audited.",
                schema(
                    linkedMapOf(
                        "action" to t("action id from ontology_describe"), "target" to t("object key"),
                        "linkTarget" to t("target key for link actions"),
                        "params" to linkedMapOf("type" to "object"), "dryRun" to linkedMapOf("type" to "boolean", "default" to true),
                    ),
                    listOf("action"),
                ),
            ),
            ToolDescriptor(
                "ontology_lineage",
                "Impact analysis (downstream dependents) or provenance (upstream sources) for an object type, field, metric or consumer.",
                schema(
                    linkedMapOf(
                        "node" to linkedMapOf(
                            "type" to "object",
                            "properties" to linkedMapOf(
                                "kind" to linkedMapOf("type" to "string", "enum" to NodeKind.values().map { it.name }),
                                "name" to t("type id, metric id, source, transform or consumer name"),
                                "field" to t("property name (FIELD nodes only)"),
                            ),
                            "required" to listOf("kind", "name"),
                        ),
                        "direction" to linkedMapOf("type" to "string", "enum" to listOf("downstream", "upstream")),
                        "maxDepth" to n("1..64"),
                    ),
                    listOf("node"),
                ),
            ),
        )
    }
}
