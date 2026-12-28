package com.infinitum.ontology.query

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.Direction
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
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

class TraverseSelfLinkDirectionTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-23T12:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))

    private fun engine(): QueryEngine {
        val o = Ontology()
        o.registerObjectType(ObjectType("Node", 1, properties = linkedMapOf("nodeId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("next", "Node", "Node", Cardinality.MANY_TO_MANY))
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Node", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        for (k in listOf("a", "b", "c", "d")) store.upsert("Node", mapOf("nodeId" to k))
        store.link("next", "a", "b")
        store.link("next", "a", "c")
        store.link("next", "b", "d")
        store.link("next", "c", "d")
        store.link("next", "d", "d")
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    private fun ref(k: String) = ObjectRef("Node", k)

    @Test
    fun selfLinkNeverLoopsAndEachNodeReportedOnce() {
        val r = engine().traverse(admin, "Node", "a", 5, direction = Direction.OUTGOING)
        assertEquals(listOf("b", "c", "d"), r.map { it.end.key })
        assertEquals(listOf(1, 1, 2), r.map { it.depth })
    }

    @Test
    fun incomingDirectionWalksBackwards() {
        val r = engine().traverse(admin, "Node", "d", 2, direction = Direction.INCOMING)
        assertEquals(listOf("b", "c", "a"), r.map { it.end.key }.let { listOf(it[0], it[1], it[2]) })
        assertEquals(1, r.first().depth)
    }

    @Test
    fun targetTypeUnknownRejectedAndFilterKeepsMatches() {
        val e = engine()
        try {
            e.traverse(admin, "Node", "a", 2, targetType = "Nope")
            org.junit.Assert.fail("expected validation error")
        } catch (ex: OntologyValidationException) {
            assertTrue(ex.message!!.contains("Nope"))
        }
        assertEquals(3, e.traverse(admin, "Node", "a", 2, direction = Direction.OUTGOING, targetType = "Node").size)
    }

    @Test
    fun findPathsToSelfReturnsNothing() {
        assertTrue(engine().findPaths(admin, ref("a"), ref("a"), 4).isEmpty())
    }
}
