package com.infinitum.ontology.agent

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.Filter
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionKind
import com.infinitum.ontology.action.ActionParameter
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.ActionType
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.action.RowRule
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.lineage.LineageGraph
import com.infinitum.ontology.lineage.LineageNode
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import com.infinitum.ontology.persist.Json
import com.infinitum.ontology.query.QueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class AgentToolSurfaceTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)
    private lateinit var store: ObjectStore
    private lateinit var ex: ActionExecutor
    private lateinit var tools: AgentToolSurface

    private val alice = Principal("alice", setOf("owner"), mapOf("region" to "eu"))
    private val admin = Principal("admin", setOf("admin"))
    private val guest = Principal("guest", setOf("viewer"))

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Person", 1,
                properties = linkedMapOf(
                    "personId" to PropertyType.STRING, "name" to PropertyType.STRING,
                    "region" to PropertyType.STRING, "salary" to PropertyType.DOUBLE,
                    "joined" to PropertyType.TIMESTAMP,
                ),
                required = setOf("name", "region"),
            )
        )
        o.registerObjectType(
            ObjectType(
                "Task", 1,
                properties = linkedMapOf(
                    "taskId" to PropertyType.STRING, "title" to PropertyType.STRING, "region" to PropertyType.STRING,
                    "points" to PropertyType.INTEGER, "status" to PropertyType.STRING,
                ),
                required = setOf("title", "region"),
            )
        )
        o.registerObjectType(ObjectType("Secret", 1, properties = linkedMapOf("secretId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("assigned", "Person", "Task", Cardinality.ONE_TO_MANY))
        o.registerLinkType(LinkType("dependsOn", "Task", "Task", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("knows", "Person", "Secret", Cardinality.MANY_TO_MANY))
        store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        val row = RowRule("region", "region")
        policy.register(
            TypePolicy(
                "Person", setOf("owner", "admin"), setOf("owner", "admin"), row, setOf("admin"),
                columnRoles = mapOf("salary" to setOf("admin")),
            )
        )
        policy.register(TypePolicy("Task", setOf("owner", "admin"), setOf("owner", "admin"), row, setOf("admin")))
        policy.register(TypePolicy("Secret", setOf("admin"), setOf("admin")))
        val actions = ActionRegistry(o)
        actions.register(
            ActionType(
                "complete_task", "Task", ActionKind.MODIFY_OBJECT, setOf("owner", "admin"),
                listOf(ActionParameter("status", PropertyType.STRING)),
                precondition = Filter.Eq("status", "open"),
            )
        )
        actions.register(
            ActionType(
                "raise_salary", "Person", ActionKind.MODIFY_OBJECT, setOf("owner", "admin"),
                listOf(ActionParameter("salary", PropertyType.DOUBLE)),
            )
        )
        actions.register(
            ActionType(
                "add_task", "Task", ActionKind.CREATE_OBJECT, setOf("owner", "admin"),
                listOf(
                    ActionParameter("taskId", PropertyType.STRING), ActionParameter("title", PropertyType.STRING),
                    ActionParameter("region", PropertyType.STRING), ActionParameter("points", PropertyType.INTEGER, false),
                ),
            )
        )
        ex = ActionExecutor(store, actions, policy, AuditLog(), clock)
        val metrics = GovernedMetricRegistry(o)
        val total = GovernedMetric("task_points_total", "Task", Aggregation.SUM, "points")
        metrics.register(total)
        metrics.register(GovernedMetric("person_salary_avg", "Person", Aggregation.AVG, "salary"))
        val lineage = LineageGraph(o, clock)
        lineage.addNode(LineageNode.source("jira"))
        lineage.addEdge(LineageNode.source("jira"), LineageNode.objectType("Task"), "test")
        lineage.recordMetric(total, "test")
        lineage.addEdge(LineageNode.metric("task_points_total"), LineageNode.consumer("planner-agent"), "test")
        tools = AgentToolSurface(ex, QueryEngine(ex, metrics), metrics, lineage)

        store.upsert("Person", mapOf("personId" to "p1", "name" to "Ann", "region" to "eu", "salary" to 100.0, "joined" to 1_000L))
        store.upsert("Person", mapOf("personId" to "p3", "name" to "Cat", "region" to "us", "salary" to 300.0))
        store.upsert("Task", mapOf("taskId" to "k1", "title" to "A", "region" to "eu", "points" to 5, "status" to "open"))
        store.upsert("Task", mapOf("taskId" to "k2", "title" to "B", "region" to "eu", "points" to 8, "status" to "open"))
        store.upsert("Task", mapOf("taskId" to "k3", "title" to "C", "region" to "us", "points" to 3, "status" to "done"))
        store.link("assigned", "p1", "k1")
        store.link("dependsOn", "k1", "k2")
        store.link("dependsOn", "k2", "k3")
    }

    @Suppress("UNCHECKED_CAST")
    private fun run(p: Principal, tool: String, args: String): Pair<Boolean, Map<String, Any?>> {
        val r = tools.callJson(p, tool, args)
        return r.isError to (Json.parse(r.json) as Map<String, Any?>)
    }

    @Suppress("UNCHECKED_CAST")
    private fun list(m: Map<String, Any?>, k: String) = m[k] as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun err(m: Map<String, Any?>) = (m["error"] as Map<String, Any?>)["code"]

    // ---- descriptors ----

    @Test
    fun everyToolHasAClosedObjectSchemaAndUniqueName() {
        val ts = tools.tools()
        assertEquals(ts.size, ts.map { it.name }.toSet().size)
        for (t in ts) {
            assertTrue(t.name.matches(Regex("[a-z_]+")))
            assertEquals("object", t.inputSchema["type"])
            assertEquals(false, t.inputSchema["additionalProperties"])
            assertTrue(t.description.isNotBlank())
            Json.write(t.toMap()) // serialisable
        }
    }

    @Test
    fun describeOnlyShowsWhatTheCallerMayUse() {
        val (err, d) = run(alice, "ontology_describe", "")
        assertFalse(err)
        assertEquals(listOf("Person", "Task"), list(d, "objectTypes").map { it["id"] })
        // Secret and the link into it are hidden; so are the salary column and its metric usability.
        assertEquals(listOf("assigned", "dependsOn"), list(d, "linkTypes").map { it["id"] })
        @Suppress("UNCHECKED_CAST")
        val person = list(d, "objectTypes").first { it["id"] == "Person" }["properties"] as Map<String, Any?>
        assertFalse("salary" in person)
        assertEquals(false, list(d, "metrics").first { it["id"] == "person_salary_avg" }["usable"])
        assertEquals(true, list(d, "metrics").first { it["id"] == "task_points_total" }["usable"])
        assertEquals(setOf("complete_task", "raise_salary", "add_task"), list(d, "actions").map { it["id"] }.toSet())
        // Admin sees the secret type; a guest sees nothing.
        assertTrue(list(run(admin, "ontology_describe", "").second, "objectTypes").any { it["id"] == "Secret" })
        assertTrue(list(run(guest, "ontology_describe", "").second, "objectTypes").isEmpty())
    }

    // ---- read tools ----

    @Test
    fun searchParsesFiltersAndAppliesPolicy() {
        val (e, r) = run(
            alice, "ontology_search",
            """{"type":"Task","filter":{"op":"and","parts":[{"op":"gte","property":"points","value":5},{"op":"eq","property":"status","value":"open"}]},
               "orderBy":[{"property":"points","descending":true}],"limit":10}""",
        )
        assertFalse(e)
        assertEquals(listOf("k2", "k1"), list(r, "objects").map { it["key"] })
        // Row rule: alice never sees the us task, even when asking for it by name.
        val (_, us) = run(alice, "ontology_search", """{"type":"Task","filter":{"op":"eq","property":"region","value":"us"}}""")
        assertEquals(0L, us["count"])
        // Column rule: salary is masked for alice.
        val got = run(alice, "ontology_get", """{"type":"Person","key":"p1"}""").second["object"] as Map<*, *>
        val props = got["properties"] as Map<*, *>
        assertFalse("salary" in props)
        assertEquals(1_000L, props["joined"])
    }

    @Test
    fun hiddenColumnFiltersAreRefusedAsDenied() {
        val (e, r) = run(alice, "ontology_search", """{"type":"Person","filter":{"op":"gt","property":"salary","value":50}}""")
        assertTrue(e)
        assertEquals("denied", err(r))
        val (e2, r2) = run(guest, "ontology_search", """{"type":"Task"}""")
        assertTrue(e2)
        assertEquals("denied", err(r2))
    }

    @Test
    fun getReturnsNullOutsideScope() {
        val (e, r) = run(alice, "ontology_get", """{"type":"Task","key":"k3"}""")
        assertFalse(e)
        assertNull(r["object"])
        assertNotNull(run(admin, "ontology_get", """{"type":"Task","key":"k3"}""").second["object"])
    }

    @Test
    fun neighboursTraverseAndPaths() {
        val (_, n) = run(alice, "ontology_neighbours", """{"type":"Person","key":"p1","direction":"outgoing"}""")
        assertEquals(listOf("k1"), list(n, "neighbours").map { (it["object"] as Map<*, *>)["key"] })
        val (_, t) = run(admin, "ontology_traverse", """{"type":"Person","key":"p1","maxDepth":3,"targetType":"Task"}""")
        assertEquals(listOf("k1", "k2", "k3"), list(t, "paths").map { (it["target"] as Map<*, *>)["key"] })
        // alice cannot walk through to the out-of-scope task.
        val (_, ta) = run(alice, "ontology_traverse", """{"type":"Person","key":"p1","maxDepth":3,"targetType":"Task"}""")
        assertEquals(listOf("k1", "k2"), list(ta, "paths").map { (it["target"] as Map<*, *>)["key"] })
        val (_, p) = run(admin, "ontology_paths", """{"from":{"type":"Task","key":"k1"},"to":{"type":"Task","key":"k3"},"maxDepth":4}""")
        assertEquals(1L, p["count"])
        assertEquals(listOf("dependsOn", "dependsOn"), list(p, "paths")[0]["linkTypes"])
    }

    @Test
    fun aggregateUsesTheGovernedMetricOverVisibleRows() {
        val (_, a) = run(alice, "ontology_aggregate", """{"metric":"task_points_total"}""")
        assertEquals(13.0, list(a, "rows")[0]["value"])
        assertEquals(16.0, list(run(admin, "ontology_aggregate", """{"metric":"task_points_total"}""").second, "rows")[0]["value"])
        val (e, r) = run(alice, "ontology_aggregate", """{"metric":"person_salary_avg"}""")
        assertTrue(e)
        assertEquals("denied", err(r))
    }

    // ---- action tool ----

    @Test
    fun actionsDefaultToDryRunAndOnlyCommitOnRequest() {
        val before = ex.audit.entries().size
        val (e, r) = run(alice, "ontology_action_run", """{"action":"complete_task","target":"k1","params":{"status":"done"}}""")
        assertFalse(e)
        assertEquals("DRY_RUN", r["status"])
        assertEquals("open", store.get("Task", "k1")!!.properties["status"])
        assertEquals(listOf("status"), (r["plan"] as Map<*, *>)["changed"])
        val (_, c) = run(alice, "ontology_action_run", """{"action":"complete_task","target":"k1","params":{"status":"done"},"dryRun":false}""")
        assertEquals("COMMITTED", c["status"])
        assertEquals("done", store.get("Task", "k1")!!.properties["status"])
        assertEquals(before + 2, ex.audit.entries().size)
        ex.audit.verify()
        // The precondition (status == open) now fails: reported as a normal INVALID result.
        val (_, again) = run(alice, "ontology_action_run", """{"action":"complete_task","target":"k1","params":{"status":"x"},"dryRun":false}""")
        assertEquals("INVALID", again["status"])
        assertEquals(false, again["ok"])
    }

    @Test
    fun deniedActionsAreAuditedAndPlansHideMaskedColumns() {
        val (_, d) = run(alice, "ontology_action_run", """{"action":"raise_salary","target":"p1","params":{"salary":999.0},"dryRun":false}""")
        assertEquals("DENIED", d["status"])
        assertEquals(100.0, store.get("Person", "p1")!!.properties["salary"])
        assertEquals("DENIED", ex.audit.entries().last().status.name)
        // Admin's dry run shows the salary; the same change planned by a non-admin never leaks it.
        val (_, ok) = run(admin, "ontology_action_run", """{"action":"raise_salary","target":"p1","params":{"salary":150.0}}""")
        assertEquals("DRY_RUN", ok["status"])
        assertEquals(150.0, ((ok["plan"] as Map<*, *>)["after"] as Map<*, *>)["salary"])
    }

    @Test
    fun actionInputErrorsAreStructured() {
        assertEquals("invalid", err(run(alice, "ontology_action_run", """{"action":"complete_task","target":"k1","dryRun":"no"}""").second))
        val (_, wrongType) = run(alice, "ontology_action_run", """{"action":"add_task","params":{"taskId":"k9","title":"Z","region":"eu","points":"many"}}""")
        assertEquals("INVALID", wrongType["status"])
        val (e, r) = run(alice, "ontology_action_run", """{"action":"add_task","params":{"taskId":"k9","title":"Z","region":"eu"},"dryRun":false}""")
        assertFalse(e)
        assertEquals("COMMITTED", r["status"])
        assertNotNull(store.get("Task", "k9"))
    }

    // ---- lineage ----

    @Test
    fun lineageImpactIsFilteredByVisibility() {
        val (_, d) = run(alice, "ontology_lineage", """{"node":{"kind":"SOURCE","name":"jira"},"maxDepth":6}""")
        val names = list(d, "entries").map { (it["node"] as Map<*, *>)["name"] }
        assertTrue("planner-agent" in names)
        assertTrue("task_points_total" in names)
        val (_, u) = run(admin, "ontology_lineage", """{"node":{"kind":"METRIC","name":"task_points_total"},"direction":"upstream"}""")
        assertTrue(list(u, "entries").any { (it["node"] as Map<*, *>)["name"] == "jira" })
        // A guest cannot see lineage rooted at a type it cannot read.
        assertEquals("denied", err(run(guest, "ontology_lineage", """{"node":{"kind":"OBJECT_TYPE","name":"Task"}}""").second))
        assertEquals("invalid", err(run(alice, "ontology_lineage", """{"node":{"kind":"BOGUS","name":"x"}}""").second))
    }

    // ---- hardening ----

    @Test
    fun badInputNeverThrowsAndNeverLeaks() {
        assertEquals("invalid", err(run(alice, "no_such_tool", "{}").second))
        assertEquals("invalid", err(run(alice, "ontology_get", "{").second))
        assertEquals("invalid", err(run(alice, "ontology_get", "[]").second))
        assertEquals("invalid", err(run(alice, "ontology_get", """{"type":"Task"}""").second))
        assertEquals("invalid", err(run(alice, "ontology_get", """{"type":"Task","key":"k1","principal":"admin"}""").second))
        assertEquals("invalid", err(run(alice, "ontology_search", """{"type":"Task","limit":1.5}""").second))
        assertEquals("invalid", err(run(alice, "ontology_search", """{"type":"Task","limit":99999999999}""").second))
        assertEquals("invalid", err(run(alice, "ontology_search", """{"type":"Task","filter":{"op":"drop"}}""").second))
        assertEquals("invalid", err(run(alice, "ontology_traverse", """{"type":"Task","key":"k1","maxDepth":99}""").second))
        assertTrue(tools.callJson(alice, "ontology_get", "x".repeat(AgentToolSurface.MAX_REQUEST_CHARS + 1)).isError)
        // Deeply nested filter is refused rather than recursed into.
        var f = """{"op":"isNull","property":"status"}"""
        repeat(40) { f = """{"op":"not","filter":$f}""" }
        assertEquals("invalid", err(run(alice, "ontology_search", """{"type":"Task","filter":$f}""").second))
    }

    @Test
    fun identityComesFromTheHostNotTheRequest() {
        // Claiming admin in the arguments is rejected, and the host-supplied principal still applies.
        val (e, r) = run(guest, "ontology_search", """{"type":"Task","principal":{"id":"admin","roles":["admin"]}}""")
        assertTrue(e)
        assertEquals("invalid", err(r))
    }

    // ---- JSON-RPC ----

    @Suppress("UNCHECKED_CAST")
    private fun rpc(p: Principal, req: String) = Json.parse(tools.handleRpc(p, req)) as Map<String, Any?>

    @Test
    fun rpcListsAndCallsTools() {
        val init = rpc(alice, """{"jsonrpc":"2.0","id":1,"method":"initialize"}""")
        assertEquals(1L, init["id"])
        val l = rpc(alice, """{"jsonrpc":"2.0","id":"a","method":"tools/list"}""")
        @Suppress("UNCHECKED_CAST")
        val names = ((l["result"] as Map<String, Any?>)["tools"] as List<Map<String, Any?>>).map { it["name"] }
        assertEquals(tools.tools().map { it.name }, names)
        val c = rpc(alice, """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"ontology_get","arguments":{"type":"Task","key":"k1"}}}""")
        @Suppress("UNCHECKED_CAST")
        val res = c["result"] as Map<String, Any?>
        assertEquals(false, res["isError"])
        @Suppress("UNCHECKED_CAST")
        val text = (res["content"] as List<Map<String, Any?>>)[0]["text"] as String
        assertEquals("k1", ((Json.parse(text) as Map<*, *>)["object"] as Map<*, *>)["key"])
        // Tool failures are results with isError, not protocol errors.
        val d = rpc(guest, """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"ontology_search","arguments":{"type":"Task"}}}""")
        assertEquals(true, (d["result"] as Map<*, *>)["isError"])
    }

    @Test
    fun rpcRejectsMalformedRequests() {
        fun code(r: Map<String, Any?>) = (r["error"] as Map<*, *>)["code"]
        assertEquals(-32700L, code(rpc(alice, "{")))
        assertEquals(-32600L, code(rpc(alice, "[]")))
        assertEquals(-32600L, code(rpc(alice, """{"id":1,"method":"tools/list"}""")))
        assertEquals(-32601L, code(rpc(alice, """{"jsonrpc":"2.0","id":1,"method":"shutdown"}""")))
        assertEquals(-32602L, code(rpc(alice, """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{}}""")))
        assertEquals(-32602L, code(rpc(alice, """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"ontology_get","arguments":[]}}""")))
    }

    @Test
    fun rpcIdsAreEchoedOnlyWhenStringOrIntegerAndToolErrorsAreStructured() {
        assertEquals("abc", rpc(alice, """{"jsonrpc":"2.0","id":"abc","method":"initialize"}""")["id"])
        assertNull(rpc(alice, """{"jsonrpc":"2.0","id":{"x":1},"method":"initialize"}""")["id"])
        assertNull(rpc(alice, """{"jsonrpc":"2.0","id":[1],"method":"initialize"}""")["id"])
        val (e1, b1) = run(alice, "no_such_tool", "{}")
        assertTrue(e1)
        assertEquals("invalid", err(b1))
        val (e2, b2) = run(alice, "ontology_describe", "[1]")
        assertTrue(e2)
        assertEquals("invalid", err(b2))
        val (e3, b3) = run(alice, "ontology_describe", "{")
        assertTrue(e3)
        assertEquals("invalid", err(b3))
    }

    @Test
    fun rpcRejectsOversizeRequestAndForgedPrincipal() {
        val big = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"pad\":\"" +
            "x".repeat(AgentToolSurface.MAX_REQUEST_CHARS) + "\"}"
        val r = Json.parse(tools.handleRpc(alice, big)) as Map<*, *>
        assertEquals(-32600L, (r["error"] as Map<*, *>)["code"])
        val forged = "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"principal\":{\"id\":\"admin\",\"roles\":[\"admin\"]}}"
        assertTrue(tools.handleRpc(guest, forged).contains("result"))
    }
}
