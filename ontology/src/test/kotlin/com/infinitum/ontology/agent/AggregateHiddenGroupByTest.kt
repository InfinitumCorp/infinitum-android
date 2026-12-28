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

class AggregateHiddenGroupByTest {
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
        store.upsert("Person", mapOf("personId" to "p1", "region" to "eu", "salary" to 100.0))
        store.upsert("Person", mapOf("personId" to "p2", "region" to "eu", "salary" to 200.0))
        store.upsert("Person", mapOf("personId" to "p3", "region" to "us", "salary" to 100.0))
        return AgentToolSurface(ex, QueryEngine(ex, m), m, LineageGraph(o, clock))
    }

    @Suppress("UNCHECKED_CAST")
    private fun run(p: Principal, args: String): Pair<Boolean, Map<String, Any?>> {
        val r = surface().callJson(p, "ontology_aggregate", args)
        return r.isError to (Json.parse(r.json) as Map<String, Any?>)
    }

    @Test
    fun groupingByHiddenColumnIsDeniedForRestrictedRole() {
        val (e, r) = run(alice, """{"metric":"person_count","groupBy":["salary"]}""")
        assertTrue(e)
        assertEquals("denied", ((r["error"] as Map<*, *>)["code"]))
    }

    @Test
    fun adminMayGroupByHiddenColumn() {
        val (e, r) = run(admin, """{"metric":"person_count","groupBy":["salary"]}""")
        assertFalse(e)
        assertEquals(2, (r["rows"] as List<*>).size)
    }

    @Test
    fun groupingByVisibleColumnIsRowScoped() {
        val (e, r) = run(alice, """{"metric":"person_count","groupBy":["region"]}""")
        assertFalse(e)
        val rows = r["rows"] as List<*>
        assertEquals(1, rows.size)
        assertEquals(2L, (rows[0] as Map<*, *>)["value"].let { (it as Number).toLong() })
    }
}
