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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SearchPageBoundsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))

    private fun engine(n: Int): QueryEngine {
        val o = Ontology()
        o.registerObjectType(ObjectType("Item", 1, properties = linkedMapOf("itemId" to PropertyType.STRING, "rank" to PropertyType.INTEGER), required = setOf("rank")))
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Item", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        for (i in 0 until n) store.upsert("Item", mapOf("itemId" to "k%03d".format(i), "rank" to i))
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    @Test fun maxLimitIsAcceptedAndReturnsEverythingWhenSmaller() {
        val q = engine(5)
        assertEquals(5, q.search(admin, "Item", limit = QueryEngine.MAX_LIMIT).size)
    }

    @Test fun lastPageHoldsTheRemainder() {
        val q = engine(5)
        val order = listOf(SortKey("rank"))
        assertEquals(listOf("k004"), q.search(admin, "Item", orderBy = order, limit = 2, offset = 4).map { it.key })
        assertEquals(listOf("k003", "k004"), q.search(admin, "Item", orderBy = order, limit = 2, offset = 3).map { it.key })
        assertTrue(q.search(admin, "Item", orderBy = order, limit = 2, offset = 5).isEmpty())
    }

    @Test fun pagesPartitionTheResultExactly() {
        val q = engine(7)
        val order = listOf(SortKey("rank", descending = true))
        val all = q.search(admin, "Item", orderBy = order).map { it.key }
        val paged = (0 until 7 step 3).flatMap { q.search(admin, "Item", orderBy = order, limit = 3, offset = it).map { o -> o.key } }
        assertEquals(all, paged)
    }
}
