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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class RpcProtocolErrorsTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneOffset.UTC)
    private val p = Principal("alice", setOf("owner"))

    private fun surface(): AgentToolSurface {
        val o = Ontology()
        val store = ObjectStore(o, clock)
        val ex = ActionExecutor(store, ActionRegistry(o), AccessPolicy(o), AuditLog(), clock)
        val m = GovernedMetricRegistry(o)
        return AgentToolSurface(ex, QueryEngine(ex, m), m, LineageGraph(o, clock))
    }

    @Suppress("UNCHECKED_CAST")
    private fun rpc(req: String): Map<String, Any?> = Json.parse(surface().handleRpc(p, req)) as Map<String, Any?>

    private fun code(r: Map<String, Any?>): Long = ((r["error"] as Map<*, *>)["code"] as Number).toLong()

    @Test fun malformedJsonIsParseError() {
        assertEquals(-32700L, code(rpc("{not json")))
    }

    @Test fun nonObjectRequestIsInvalid() {
        assertEquals(-32600L, code(rpc("[1,2]")))
    }

    @Test fun wrongVersionIsInvalidAndEchoesId() {
        val r = rpc("""{"jsonrpc":"1.0","id":7,"method":"tools/list"}""")
        assertEquals(-32600L, code(r))
        assertEquals(7L, (r["id"] as Number).toLong())
    }

    @Test fun unsupportedIdTypeIsDroppedNotEchoed() {
        val r = rpc("""{"jsonrpc":"2.0","id":{"x":1},"method":"nope"}""")
        assertEquals(-32601L, code(r))
        assertNull(r["id"])
    }

    @Test fun unknownMethodIsNotFound() {
        assertEquals(-32601L, code(rpc("""{"jsonrpc":"2.0","id":"a","method":"resources/list"}""")))
    }

    @Test fun toolsCallNeedsStringNameAndObjectArguments() {
        assertEquals(-32602L, code(rpc("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":5}}""")))
        assertEquals(
            -32602L,
            code(rpc("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"ontology_describe","arguments":[1]}}""")),
        )
    }

    @Test fun unknownToolReturnsToolErrorNotProtocolError() {
        val r = rpc("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"drop_everything"}}""")
        assertTrue(r["error"] == null)
        assertEquals(true, (r["result"] as Map<*, *>)["isError"])
    }
}
