package com.infinitum.ontology.lineage

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LineageDuplicateImpactTest {
    private fun graph(): LineageGraph {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING, "size" to PropertyType.STRING)),
        )
        return LineageGraph(o)
    }

    @Test
    fun duplicateEdgeIsIgnoredAndNotRecordedTwice() {
        val g = graph()
        val a = LineageNode.source("store")
        val b = LineageNode.objectType("Record")
        assertTrue(g.addEdge(a, b, "system") != null)
        assertNull(g.addEdge(a, b, "other"))
        assertEquals(1, g.edges().size)
        assertEquals("system", g.edges().single().recordedBy)
    }

    @Test
    fun objectTypeImpactIncludesDownstreamOfItsFields() {
        val g = graph()
        val rec = LineageNode.objectType("Record")
        val size = LineageNode.field("Record", "size")
        val agent = LineageNode.consumer("agent")
        g.addEdge(size, agent, "system")
        g.addNode(rec)
        assertEquals(listOf(agent), g.impact(rec).nodes)
    }

    @Test
    fun rejectedEdgeLeavesNoOrphanNode() {
        val g = graph()
        val bad = LineageNode.field("Record", "missing")
        assertThrows(OntologyValidationException::class.java) { g.addEdge(LineageNode.source("s"), bad, "system") }
        assertTrue(g.nodes().isEmpty())
    }
}
