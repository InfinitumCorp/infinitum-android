package com.infinitum.ontology.lineage

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class LineageRulesTest {
    private lateinit var o: Ontology
    private lateinit var g: LineageGraph
    private val src = LineageNode.source("store")
    private val tr = LineageNode.transform("clean")
    private val rec = LineageNode.objectType("Record")
    private val agent = LineageNode.consumer("agent")

    @Before
    fun setUp() {
        o = Ontology()
        o.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING)))
        g = LineageGraph(o)
        g.addEdge(src, tr, "system")
        g.addEdge(tr, rec, "system")
        g.addEdge(rec, agent, "system")
    }

    @Test
    fun duplicateEdgeIsNotRecordedTwice() {
        assertNull(g.addEdge(src, tr, "system"))
        assertEquals(3, g.edges().size)
    }

    @Test
    fun cycleAndDirectionRulesAreEnforced() {
        assertThrows(OntologyValidationException::class.java) { g.addEdge(rec, tr, "system") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(tr, src, "system") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(agent, rec, "system") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(src, tr, " ") }
    }

    @Test
    fun depthLimitTruncatesImpact() {
        assertEquals(listOf(tr), g.impact(src, maxDepth = 1).nodes)
        assertEquals(listOf(tr, rec, agent), g.impact(src).nodes)
        assertEquals(listOf(agent), g.impact(src).consumers)
    }

    @Test
    fun jsonRoundTripKeepsEdgesAndImpact() {
        val back = LineageGraph.fromJson(g.toJson(), o)
        assertEquals(g.edges().map { it.from.key to it.to.key }, back.edges().map { it.from.key to it.to.key })
        assertEquals(g.impact(src).nodes, back.impact(src).nodes)
        assertNotNull(back.edges().first().recordedAt)
    }
}
