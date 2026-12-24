package com.infinitum.ontology.agent

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.lineage.LineageGraph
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

class AgentCallErrorsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-24T10:00:00Z"), ZoneOffset.UTC)
    private val p = Principal("a", setOf("admin"))

    private fun surface(): AgentToolSurface {
        val o = Ontology()
        val ex = ActionExecutor(ObjectStore(o, clock), ActionRegistry(o), AccessPolicy(o), AuditLog(), clock)
        val m = GovernedMetricRegistry(o)
        return AgentToolSurface(ex, QueryEngine(ex, m), m, LineageGraph(o, clock))
    }

    private fun code(json: String) = ((Json.parse(json) as Map<*, *>)["error"] as Map<*, *>)["code"]

    @Test
    fun unknownToolIsInvalidError() {
        val r = surface().callJson(p, "ontology_nope", "")
        assertTrue(r.isError)
        assertEquals("invalid", code(r.json))
    }

    @Test
    fun nonObjectArgumentsAreInvalid() {
        val s = surface()
        for (bad in listOf("[]", "5", "\"x\"", "{")) {
            val r = s.callJson(p, "ontology_describe", bad)
            assertTrue(bad, r.isError)
            assertEquals(bad, "invalid", code(r.json))
        }
    }

    @Test
    fun blankArgumentsMeanNoArguments() {
        assertFalse(surface().callJson(p, "ontology_describe", "  ").isError)
    }

    @Test
    fun toolNamesAreUniqueAndDescribed() {
        val t = surface().tools()
        assertEquals(t.size, t.map { it.name }.toSet().size)
        assertTrue(t.all { it.description.isNotBlank() })
    }
}
