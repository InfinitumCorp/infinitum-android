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

class FindPathsDiamondTest {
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
        store.link("next", "d", "a")
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    private fun ref(k: String) = ObjectRef("Node", k)

    @Test
    fun diamondYieldsBothSimplePathsAndNoRepeats() {
        val paths = engine().findPaths(admin, ref("a"), ref("d"), 3, direction = Direction.OUTGOING)
        assertEquals(2, paths.size)
        for (p in paths) {
            assertEquals(p.nodes.size, p.nodes.toSet().size)
            assertEquals(ref("a"), p.nodes.first())
            assertEquals(ref("d"), p.nodes.last())
        }
    }

    @Test
    fun maxPathsCapsResultsAndDepthLimitsHops() {
        val q = engine()
        assertEquals(1, q.findPaths(admin, ref("a"), ref("d"), 3, direction = Direction.OUTGOING, maxPaths = 1).size)
        assertTrue(q.findPaths(admin, ref("a"), ref("d"), 1, direction = Direction.OUTGOING).isEmpty())
    }

    @Test
    fun zeroHopPathIsNeverReturned() {
        assertTrue(engine().findPaths(admin, ref("a"), ref("a"), 1, direction = Direction.OUTGOING).isEmpty())
    }
}
