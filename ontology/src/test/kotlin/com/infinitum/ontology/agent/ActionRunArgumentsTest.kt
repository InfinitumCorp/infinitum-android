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

class ActionRunArgumentsTest {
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

    @Suppress("UNCHECKED_CAST")
    private fun run(args: String): Pair<Boolean, Map<String, Any?>> {
        val r = surface.callJson(admin, "ontology_action_run", args)
        return r.isError to (Json.parse(r.json) as Map<String, Any?>)
    }

    @Test
    fun omittedDryRunNeverWrites() {
        val (e, r) = run("""{"action":"add_note","params":{"noteId":"n1","text":"hi"}}""")
        assertFalse(e)
        assertEquals(null, store.get("Note", "n1"))
        assertNotNull(r["plan"])
    }

    @Test
    fun explicitCommitWrites() {
        val (e, _) = run("""{"action":"add_note","params":{"noteId":"n1","text":"hi"},"dryRun":false}""")
        assertFalse(e)
        assertNotNull(store.get("Note", "n1"))
    }

    @Test
    fun unknownArgumentIsRejectedBeforeAnyWrite() {
        val (e, _) = run("""{"action":"add_note","params":{"noteId":"n1","text":"hi"},"dryRun":false,"force":true}""")
        assertTrue(e)
        assertEquals(null, store.get("Note", "n1"))
    }

    @Test
    fun paramsMustBeAnObject() {
        val (e, _) = run("""{"action":"add_note","params":["n1","hi"],"dryRun":false}""")
        assertTrue(e)
        assertEquals(null, store.get("Note", "n1"))
    }

    @Test
    fun missingActionNameIsRejected() {
        val (e, _) = run("""{"params":{"noteId":"n1","text":"hi"}}""")
        assertTrue(e)
    }
}
