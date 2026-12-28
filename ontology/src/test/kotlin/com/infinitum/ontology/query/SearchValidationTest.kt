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
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SearchValidationTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))
    private val viewer = Principal("viewer", setOf("viewer"))

    private fun engine(): QueryEngine {
        val o = Ontology()
        o.registerObjectType(ObjectType("Item", 1, properties = linkedMapOf("itemId" to PropertyType.STRING, "rank" to PropertyType.INTEGER, "secret" to PropertyType.STRING), required = setOf("rank")))
        val store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Item", setOf("admin", "viewer"), setOf("admin"), null, setOf("admin"), mapOf("secret" to setOf("admin"))))
        val ex = ActionExecutor(store, ActionRegistry(o), policy, AuditLog(), clock)
        for (i in 0 until 3) store.upsert("Item", mapOf("itemId" to "k$i", "rank" to i, "secret" to "s$i"))
        return QueryEngine(ex, GovernedMetricRegistry(o))
    }

    private inline fun <reified T : Throwable> fails(block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            if (e is T) return
            throw e
        }
        fail("expected ${T::class.simpleName}")
    }

    @Test fun unknownTypeRejected() = fails<OntologyValidationException> { engine().search(admin, "Nope") }
    @Test fun negativeOffsetRejected() = fails<OntologyValidationException> { engine().search(admin, "Item", offset = -1) }
    @Test fun zeroLimitRejected() = fails<OntologyValidationException> { engine().search(admin, "Item", limit = 0) }
    @Test fun overMaxLimitRejected() = fails<OntologyValidationException> { engine().search(admin, "Item", limit = QueryEngine.MAX_LIMIT + 1) }
    @Test fun duplicateSortRejected() = fails<OntologyValidationException> {
        engine().search(admin, "Item", orderBy = listOf(SortKey("rank"), SortKey("rank", true)))
    }
    @Test fun sortOnHiddenColumnDenied() = fails<SecurityException> {
        engine().search(viewer, "Item", orderBy = listOf(SortKey("secret")))
    }
    @Test fun adminMaySortOnRestrictedColumn() {
        val r = engine().search(admin, "Item", orderBy = listOf(SortKey("secret", true)))
        assertEquals(listOf("k2", "k1", "k0"), r.map { it.properties["itemId"] })
    }
}
