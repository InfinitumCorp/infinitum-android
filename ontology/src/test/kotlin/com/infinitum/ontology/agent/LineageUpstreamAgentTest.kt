package com.infinitum.ontology.agent

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRegistry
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class LineageUpstreamAgentTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC)
    private val alice = Principal("alice", setOf("owner"), mapOf("region" to "eu"))
    private val admin = Principal("admin", setOf("admin"))

    private fun surface(): AgentToolSurface {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Person", 1,
                properties = linkedMapOf(
                    "personId" to PropertyType.STRING, "region" to PropertyType.STRING, "salary" to PropertyType.DOUBLE,
                ),
                required = setOf("region"),
            )
        )
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(
            TypePolicy(
                "Person", setOf("owner", "admin"), setOf("admin"), RowRule("region", "region"), setOf("admin"),
                columnRoles = mapOf("salary" to setOf("admin")),
            )
        )
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        val m = GovernedMetricRegistry(o)
        m.register(GovernedMetric("person_count", "Person", Aggregation.COUNT, null))
        m.register(GovernedMetric("total_salary", "Person", Aggregation.SUM, "salary"))
        store.upsert("Person", mapOf("personId" to "p1", "region" to "eu", "salary" to 100.0))
        store.upsert("Person", mapOf("personId" to "p2", "region" to "eu", "salary" to 200.0))
        store.upsert("Person", mapOf("personId" to "p3", "region" to "us", "salary" to 100.0))
        val g = LineageGraph(o, clock)
        g.addNode(LineageNode.source("hr"))
        g.addEdge(LineageNode.source("hr"), LineageNode.field("Person", "salary"), "test")
        g.addEdge(LineageNode.field("Person", "salary"), LineageNode.consumer("payroll-agent"), "test")
        g.addEdge(LineageNode.source("hr"), LineageNode.field("Person", "region"), "test")
        return AgentToolSurface(ex, QueryEngine(ex, m), m, g)
    }

    @Suppress("UNCHECKED_CAST")
    private fun run(p: Principal, args: String, tool: String): Pair<Boolean, Map<String, Any?>> {
        val r = surface().callJson(p, tool, args)
        return r.isError to (Json.parse(r.json) as Map<String, Any?>)
    }

    @Suppress("UNCHECKED_CAST")
    private fun names(r: Map<String, Any?>) = (r["entries"] as List<*>).map {
        ((it as Map<*, *>)["node"] as Map<*, *>).let { n -> "${n["kind"]}:${n["name"]}:${n["field"]}" }.lowercase()
    }

    private val root = """{"node":{"kind":"SOURCE","name":"hr"},"maxDepth":6}"""


    private val consumer = """{"node":{"kind":"CONSUMER","name":"payroll-agent"},"direction":"upstream","maxDepth":6}"""

    @Test
    fun upstreamProvenanceHidesColumnAndPathsThroughIt() {
        val (e, r) = run(alice, consumer, "ontology_lineage")
        assertFalse(e)
        assertEquals("upstream", r["direction"])
        val n = names(r)
        assertFalse(n.any { it.endsWith(":salary") })
        assertFalse(n.any { it.startsWith("source:hr") })
    }

    @Test
    fun adminSeesFullUpstreamProvenance() {
        val (e, r) = run(admin, consumer, "ontology_lineage")
        assertFalse(e)
        val n = names(r)
        assertTrue(n.any { it.endsWith(":salary") })
        assertTrue(n.any { it.startsWith("source:hr") })
    }

    @Test
    fun unknownDirectionIsRejected() {
        val (e, _) = run(admin, """{"node":{"kind":"SOURCE","name":"hr"},"direction":"sideways"}""", "ontology_lineage")
        assertTrue(e)
    }
}
