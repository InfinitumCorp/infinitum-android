package com.infinitum.ontology.query

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.Direction
import com.infinitum.ontology.LinkType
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

class TraverseMixedTypeFilterTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T09:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))

    // a(A) -owns-> b(B) -owns-> c(C); a(A) -tags-> t(C)
    private fun engine(): QueryEngine {
        val o = Ontology()
        for (t in listOf("A", "B", "C")) {
            o.registerObjectType(ObjectType(t, 1, properties = linkedMapOf("id" to PropertyType.STRING)))
        }
        o.registerLinkType(LinkType("owns", "A", "B", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("ownsC", "B", "C", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("tags", "A", "C", Cardinality.MANY_TO_MANY))
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        for (t in listOf("A", "B", "C")) {
            policy.register(TypePolicy(t, setOf("admin"), setOf("admin"), null, setOf("admin")))
        }
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        store.upsert("A", mapOf("id" to "a"))
        store.upsert("B", mapOf("id" to "b"))
        store.upsert("C", mapOf("id" to "c"))
        store.upsert("C", mapOf("id" to "t"))
        store.link("owns", "a", "b")
        store.link("ownsC", "b", "c")
        store.link("tags", "a", "t")
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    @Test
    fun targetTypeTraversesThroughIntermediateTypes() {
        val r = engine().traverse(admin, "A", "a", 3, direction = Direction.OUTGOING, targetType = "C")
        assertEquals(listOf("t", "c"), r.map { it.end.key })
        assertEquals(listOf(1, 2), r.map { it.depth })
        assertEquals(listOf("owns", "ownsC"), r.last().linkTypes)
    }

    @Test
    fun linkTypeFilterRestrictsEveryHop() {
        val r = engine().traverse(admin, "A", "a", 3, linkTypeId = "tags", direction = Direction.OUTGOING)
        assertEquals(listOf("t"), r.map { it.end.key })
    }

    @Test
    fun depthLimitStopsBeforeTarget() {
        val r = engine().traverse(admin, "A", "a", 1, direction = Direction.OUTGOING, targetType = "C")
        assertEquals(listOf("t"), r.map { it.end.key })
    }
}
