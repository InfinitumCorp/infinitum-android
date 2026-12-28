package com.infinitum.ontology.agent

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.action.RowRule
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.lineage.LineageGraph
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

class GraphScopeTest {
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
        o.registerLinkType(LinkType("knows", "Person", "Person", Cardinality.MANY_TO_MANY))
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
        store.upsert("Person", mapOf("personId" to "p1", "region" to "eu", "salary" to 100.0))
        store.upsert("Person", mapOf("personId" to "p2", "region" to "eu", "salary" to 200.0))
        store.upsert("Person", mapOf("personId" to "p3", "region" to "us", "salary" to 100.0))
        store.link("knows", "p1", "p3")
        store.link("knows", "p3", "p2")
        store.link("knows", "p1", "p2")
        return AgentToolSurface(ex, QueryEngine(ex, m), m, LineageGraph(o, clock))
    }

    @Suppress("UNCHECKED_CAST")
    private fun run(p: Principal, args: String, tool: String): Pair<Boolean, Map<String, Any?>> {
        val r = surface().callJson(p, tool, args)
        return r.isError to (Json.parse(r.json) as Map<String, Any?>)
    }

    @Test
    fun neighboursOmitOutOfScopeAndHiddenColumns() {
        val (e, r) = run(alice, """{"type":"Person","key":"p1"}""", "ontology_neighbours")
        assertFalse(e)
        val t = r.toString()
        assertTrue(t.contains("p2"))
        assertFalse(t.contains("p3"))
        assertFalse(t.contains("salary"))
    }

    @Test
    fun traverseNeverEntersOutOfScopeRows() {
        val (e, r) = run(alice, """{"type":"Person","key":"p1","maxDepth":3}""", "ontology_traverse")
        assertFalse(e)
        assertFalse(r.toString().contains("p3"))
        assertFalse(r.toString().contains("salary"))
    }

    @Test
    fun pathsNeverRouteThroughOutOfScopeRows() {
        val (e, r) = run(
            alice,
            """{"from":{"type":"Person","key":"p1"},"to":{"type":"Person","key":"p2"},"maxDepth":3}""",
            "ontology_paths",
        )
        assertFalse(e)
        assertEquals(1, (r["count"] as Number).toInt())
        assertFalse(r.toString().contains("p3"))
    }

    @Test
    fun adminSeesFullGraph() {
        val (e, r) = run(
            admin,
            """{"from":{"type":"Person","key":"p1"},"to":{"type":"Person","key":"p2"},"maxDepth":3}""",
            "ontology_paths",
        )
        assertFalse(e)
        assertEquals(2, (r["count"] as Number).toInt())
    }
}
