package com.infinitum.ontology.lineage

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LineageDepthLimitTest {
    private fun graph(): Triple<LineageGraph, LineageNode, LineageNode> {
        val o = Ontology()
        o.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING)))
        val g = LineageGraph(o)
        val src = LineageNode.source("store")
        val tr = LineageNode.transform("clean")
        val rec = LineageNode.objectType("Record")
        val agent = LineageNode.consumer("agent")
        g.addEdge(src, tr, "system")
        g.addEdge(tr, rec, "system")
        g.addEdge(rec, agent, "system")
        return Triple(g, src, agent)
    }

    @Test
    fun impactStopsAtMaxDepth() {
        val (g, src, _) = graph()
        assertEquals(1, g.impact(src, 1).entries.size)
        assertEquals(2, g.impact(src, 2).entries.size)
        assertEquals(3, g.impact(src, 3).entries.size)
    }

    @Test
    fun upstreamStopsAtMaxDepth() {
        val (g, _, agent) = graph()
        assertEquals(1, g.upstream(agent, 1).entries.size)
        assertEquals(3, g.upstream(agent, 3).entries.size)
    }

    @Test
    fun invalidDepthIsRejected() {
        val (g, src, _) = graph()
        assertThrows(OntologyValidationException::class.java) { g.impact(src, 0) }
        assertThrows(OntologyValidationException::class.java) { g.upstream(src, Int.MAX_VALUE) }
    }
}
