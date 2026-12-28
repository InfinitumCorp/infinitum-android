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

class SortTimestampMixTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC)

    private fun engine(): QueryEngine {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Event", 1, properties = linkedMapOf("eventId" to PropertyType.STRING, "at" to PropertyType.TIMESTAMP), required = setOf("at"))
        )
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Event", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        store.upsert("Event", mapOf("eventId" to "a", "at" to Instant.ofEpochMilli(3000)))
        store.upsert("Event", mapOf("eventId" to "b", "at" to 1000L))
        store.upsert("Event", mapOf("eventId" to "c", "at" to Instant.ofEpochMilli(2000)))
        store.upsert("Event", mapOf("eventId" to "d", "at" to 4000L))
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    @Test
    fun longAndInstantTimestampsSortAsOneTimeline() {
        val q = engine()
        val admin = Principal("admin", setOf("admin"))
        assertEquals(listOf("b", "c", "a", "d"), q.search(admin, "Event", orderBy = listOf(SortKey("at"))).map { it.key })
        assertEquals(listOf("d", "a", "c", "b"), q.search(admin, "Event", orderBy = listOf(SortKey("at", descending = true))).map { it.key })
    }
}
