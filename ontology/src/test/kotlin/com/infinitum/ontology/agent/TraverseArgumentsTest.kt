package com.infinitum.ontology.agent

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.AccessPolicy
import com.infinitum.ontology.action.ActionExecutor
import com.infinitum.ontology.action.ActionKind
import com.infinitum.ontology.action.ActionParameter
import com.infinitum.ontology.action.ActionRegistry
import com.infinitum.ontology.action.ActionType
import com.infinitum.ontology.action.AuditLog
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.action.TypePolicy
import com.infinitum.ontology.lineage.LineageGraph
import com.infinitum.ontology.metric.GovernedMetricRegistry
import com.infinitum.ontology.persist.Json
import com.infinitum.ontology.query.QueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class TraverseArgumentsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T06:00:00Z"), ZoneOffset.UTC)
    private val admin = Principal("admin", setOf("admin"))
    private val store: ObjectStore
    private val surface: AgentToolSurface

    init {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Note", 1, properties = linkedMapOf("noteId" to PropertyType.STRING, "text" to PropertyType.STRING))
        )
        store = ObjectStore(o, clock)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Note", setOf("admin"), setOf("admin"), null, setOf("admin")))
        val actions = ActionRegistry(o)
        actions.register(
            ActionType(
                "add_note", "Note", ActionKind.CREATE_OBJECT, setOf("admin"),
                listOf(ActionParameter("noteId", PropertyType.STRING), ActionParameter("text", PropertyType.STRING)),
            )
        )
        val ex = ActionExecutor(store, actions, policy, AuditLog(), clock)
        val m = GovernedMetricRegistry(o)
        surface = AgentToolSurface(ex, QueryEngine(ex, m), m, LineageGraph(o, clock))
    }

    private fun call(tool: String, args: String): Pair<Boolean, String> {
        val r = surface.callJson(admin, tool, args)
        return r.isError to r.json
    }

    @Test
    fun traverseRequiresMaxDepth() {
        val (e, j) = call("ontology_traverse", """{"type":"Note","key":"n1"}""")
        assertTrue(e)
        assertTrue(j.contains("invalid"))
    }

    @Test
    fun traverseRejectsUnknownArgument() {
        val (e, _) = call("ontology_traverse", """{"type":"Note","key":"n1","maxDepth":1,"limit":5}""")
        assertTrue(e)
    }

    @Test
    fun pathsRequireMaxDepthAndKnownArguments() {
        val ref = """{"type":"Note","key":"n1"}"""
        assertTrue(call("ontology_paths", """{"from":$ref,"to":$ref}""").first)
        assertTrue(call("ontology_paths", """{"from":$ref,"to":$ref,"maxDepth":2,"bogus":1}""").first)
    }

    @Test
    fun neighboursRejectsBadDirection() {
        val (e, _) = call("ontology_neighbours", """{"type":"Note","key":"n1","direction":"sideways"}""")
        assertTrue(e)
    }

    @Test
    fun unknownToolIsInvalid() {
        val (e, j) = call("ontology_nope", "{}")
        assertTrue(e)
        assertTrue(j.contains("invalid"))
    }
}
