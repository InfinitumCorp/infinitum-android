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

class TraversalBoundsTest {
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
        for (k in listOf("n1", "n2", "n3")) store.upsert("Node", mapOf("nodeId" to k))
        store.link("next", "n1", "n2")
        store.link("next", "n2", "n3")
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    @Test
    fun depthOutsideBoundsIsRejected() {
        val q = engine()
        for (d in listOf(0, -1, QueryEngine.MAX_DEPTH + 1)) {
            var thrown = false
            try { q.traverse(admin, "Node", "n1", maxDepth = d) } catch (e: OntologyValidationException) { thrown = true }
            assertTrue("traverse depth $d", thrown)
            thrown = false
            try { q.findPaths(admin, ObjectRef("Node", "n1"), ObjectRef("Node", "n3"), maxDepth = d) } catch (e: OntologyValidationException) { thrown = true }
            assertTrue("findPaths depth $d", thrown)
        }
    }

    @Test
    fun maxPathsOutsideBoundsIsRejected() {
        val q = engine()
        for (m in listOf(0, QueryEngine.MAX_PATHS + 1)) {
            var thrown = false
            try { q.findPaths(admin, ObjectRef("Node", "n1"), ObjectRef("Node", "n3"), maxDepth = 3, maxPaths = m) } catch (e: OntologyValidationException) { thrown = true }
            assertTrue("maxPaths $m", thrown)
        }
    }

    @Test
    fun maxDepthBoundaryIsAcceptedAndFindsThePath() {
        val q = engine()
        assertEquals(2, q.traverse(admin, "Node", "n1", maxDepth = QueryEngine.MAX_DEPTH, linkTypeId = "next", direction = Direction.OUTGOING).size)
        val paths = q.findPaths(admin, ObjectRef("Node", "n1"), ObjectRef("Node", "n3"), maxDepth = 2, linkTypeId = "next", direction = Direction.OUTGOING)
        assertEquals(1, paths.size)
        assertEquals(2, paths[0].depth)
    }
}
