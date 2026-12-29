package com.infinitum.ontology.query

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
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class AggregateArgumentsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))
    private val nobody = Principal("nobody", setOf("guest"))

    private fun engine(): QueryEngine {
        val o = Ontology()
        o.registerObjectType(ObjectType("Reading", 1, properties = linkedMapOf("id" to PropertyType.STRING, "room" to PropertyType.STRING, "level" to PropertyType.DOUBLE)))
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Reading", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        listOf(Triple("1", "a", 2.0), Triple("2", "a", 6.0), Triple("3", "b", 10.0)).forEach { (i, r, l) ->
            store.upsert("Reading", mapOf("id" to i, "room" to r, "level" to l))
        }
        val metrics = GovernedMetricRegistry(o)
        metrics.register(GovernedMetric("avg_level", "Reading", Aggregation.AVG, "level"))
        return QueryEngine(ex, metrics)
    }

    private fun assertInvalid(block: () -> Unit) {
        try { block(); fail("expected OntologyValidationException") } catch (_: OntologyValidationException) {}
    }

    @Test fun unknownMetricRejected() = assertInvalid { engine().aggregate(admin, "nope") }

    @Test fun duplicateGroupByRejected() = assertInvalid { engine().aggregate(admin, "avg_level", listOf("room", "room")) }

    @Test fun unknownGroupByPropertyRejected() = assertInvalid { engine().aggregate(admin, "avg_level", listOf("bogus")) }

    @Test fun unauthorisedCallerRefused() {
        try { engine().aggregate(nobody, "avg_level"); fail("expected SecurityException") } catch (_: SecurityException) {}
    }

    @Test fun groupedResultForAuthorisedCaller() {
        val rows = engine().aggregate(admin, "avg_level", listOf("room")).rows
        assertEquals(listOf(4.0, 10.0), rows.map { it.value })
    }
}
