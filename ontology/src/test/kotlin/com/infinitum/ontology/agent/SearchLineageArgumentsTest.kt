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
import com.infinitum.ontology.lineage.LineageNode
import com.infinitum.ontology.lineage.NodeKind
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

class SearchLineageArgumentsTest {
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
        val g = LineageGraph(o, clock)
        g.addEdge(LineageNode(NodeKind.SOURCE, "notes.csv"), LineageNode(NodeKind.OBJECT_TYPE, "Note"), "admin")
        surface = AgentToolSurface(ex, QueryEngine(ex, m), m, g)
    }

    private fun call(tool: String, args: String): Pair<Boolean, String> {
        val r = surface.callJson(admin, tool, args)
        return r.isError to r.json
    }

    @Test
    fun lineageRejectsBadKindDirectionAndArguments() {
        assertTrue(call("ontology_lineage", """{"node":{"kind":"planet","name":"Note"}}""").first)
        assertTrue(call("ontology_lineage", """{"node":{"kind":"object_type","name":"Note"},"direction":"sideways"}""").first)
        assertTrue(call("ontology_lineage", """{"node":{"kind":"object_type","name":"Note"},"bogus":1}""").first)
        assertTrue(call("ontology_lineage", """{"node":{"kind":"object_type","name":"Note","extra":1}}""").first)
        assertTrue(call("ontology_lineage", """{"direction":"upstream"}""").first)
    }

    @Test
    fun lineageAcceptsValidRequestAndDefaultsDownstream() {
        val (e, j) = call("ontology_lineage", """{"node":{"kind":"object_type","name":"Note"}}""")
        assertFalse(j, e)
        assertTrue(j, j.contains("\"direction\":\"downstream\""))
    }

    @Test
    fun searchRejectsBadArguments() {
        assertTrue(call("ontology_search", """{"type":"Note","bogus":1}""").first)
        assertTrue(call("ontology_search", """{"type":"Note","limit":"ten"}""").first)
        assertTrue(call("ontology_search", """{"type":"Note","orderBy":[{"property":"text","sideways":true}]}""").first)
        assertTrue(call("ontology_search", """{"type":"Note","orderBy":"text"}""").first)
        assertTrue(call("ontology_search", """{"type":"Note","filter":{"op":"nope","property":"text","value":"x"}}""").first)
        assertTrue(call("ontology_search", """{"filter":null}""").first)
    }

    @Test
    fun searchOnEmptyStoreReturnsZero() {
        val (e, j) = call("ontology_search", """{"type":"Note","limit":5}""")
        assertFalse(j, e)
        assertTrue(j.contains("\"count\":0"))
    }
}
