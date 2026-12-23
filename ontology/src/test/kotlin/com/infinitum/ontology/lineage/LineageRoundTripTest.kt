package com.infinitum.ontology.lineage

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineageRoundTripTest {
    private val src = LineageNode.source("store")
    private val tr = LineageNode.transform("clean")
    private val rec = LineageNode.objectType("Record")
    private val agent = LineageNode.consumer("agent")

    private fun ontology() = Ontology().also {
        it.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING)))
    }

    @Test
    fun jsonRoundTripPreservesEdgesAndImpact() {
        val o = ontology()
        val g = LineageGraph(o, java.time.Clock.fixed(java.time.Instant.ofEpochMilli(1_700_000_000_123), java.time.ZoneOffset.UTC))
        g.addEdge(src, tr, "system", "ingest")
        g.addEdge(tr, rec, "system")
        g.addEdge(rec, agent, "system")
        val back = LineageGraph.fromJson(g.toJson(), o)
        assertEquals(g.edges(), back.edges())
        assertEquals(g.nodes().toSet(), back.nodes().toSet())
        assertEquals(g.impact(src).nodes, back.impact(src).nodes)
    }

    @Test
    fun upstreamMirrorsImpact() {
        val g = LineageGraph(ontology())
        g.addEdge(src, tr, "system")
        g.addEdge(tr, rec, "system")
        g.addEdge(rec, agent, "system")
        assertEquals(listOf(agent), g.impact(src).consumers)
        assertTrue(g.upstream(agent).nodes.containsAll(listOf(rec, tr, src)))
    }
}
