package com.infinitum.ontology.lineage

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class LineageEdgeCasesTest {
    private lateinit var g: LineageGraph
    private val src = LineageNode.source("store")
    private val rec = LineageNode.objectType("Record")

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING)))
        g = LineageGraph(o)
        g.addEdge(src, rec, "system")
    }

    @Test
    fun unknownNodeIsRejectedForImpactAndUpstream() {
        val ghost = LineageNode.source("ghost")
        assertThrows(OntologyValidationException::class.java) { g.impact(ghost) }
        assertThrows(OntologyValidationException::class.java) { g.upstream(ghost) }
    }

    @Test
    fun outOfRangeDepthIsRejected() {
        assertThrows(OntologyValidationException::class.java) { g.impact(src, maxDepth = 0) }
        assertThrows(OntologyValidationException::class.java) { g.upstream(rec, maxDepth = -1) }
    }

    @Test
    fun leafHasNoImpactAndRootHasNoUpstream() {
        assertEquals(emptyList<LineageNode>(), g.impact(rec).nodes)
        assertEquals(emptyList<LineageNode>(), g.upstream(src).nodes)
    }

    @Test
    fun repeatedEdgeDoesNotDuplicateImpact() {
        g.addEdge(src, rec, "system")
        assertEquals(listOf(rec), g.impact(src).nodes)
    }
}
