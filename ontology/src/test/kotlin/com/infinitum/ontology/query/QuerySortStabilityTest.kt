package com.infinitum.ontology.query

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class QuerySortStabilityTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC)

    private fun engine(): QueryEngine {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Item", 1, properties = linkedMapOf("itemId" to PropertyType.STRING, "rank" to PropertyType.INTEGER), required = setOf("rank"))
        )
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Item", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        for ((k, r) in listOf("c" to 1, "a" to 1, "b" to 1, "d" to 0)) store.upsert("Item", mapOf("itemId" to k, "rank" to r))
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    @Test
    fun tiesKeepAStableOrderAcrossRepeatedCalls() {
        val q = engine()
        val admin = Principal("admin", setOf("admin"))
        val first = q.search(admin, "Item", orderBy = listOf(SortKey("rank"))).map { it.key }
        repeat(5) { assertEquals(first, q.search(admin, "Item", orderBy = listOf(SortKey("rank"))).map { it.key }) }
        assertEquals("d", first.first())
        assertEquals(setOf("a", "b", "c"), first.drop(1).toSet())
    }
}
