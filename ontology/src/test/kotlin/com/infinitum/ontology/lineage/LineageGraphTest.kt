package com.infinitum.ontology.lineage

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class LineageGraphTest {
    private lateinit var o: Ontology
    private lateinit var g: LineageGraph
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_800_000_000_000), ZoneOffset.UTC)

    private val src = LineageNode.source("encrypted_record_store")
    private val decode = LineageNode.transform("inf5_open")
    private val record = LineageNode.objectType("Record")
    private val size = LineageNode.field("Record", "sizeBytes")
    private val kind = LineageNode.field("Record", "kind")
    private val agent = LineageNode.consumer("agent:storage_assistant")

    @Before
    fun setUp() {
        o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Record", 1,
                properties = linkedMapOf(
                    "recordId" to PropertyType.STRING,
                    "kind" to PropertyType.STRING,
                    "sizeBytes" to PropertyType.INTEGER,
                    "encrypted" to PropertyType.BOOLEAN,
                ),
            )
        )
        g = LineageGraph(o, clock)
        g.addEdge(src, decode, "system")
        g.addEdge(decode, record, "system")
        g.addEdge(decode, size, "system", "length of plaintext")
    }

    @Test
    fun nodesAreCheckedAgainstOntology() {
        assertThrows(OntologyValidationException::class.java) { g.addNode(LineageNode.objectType("Nope")) }
        assertThrows(OntologyValidationException::class.java) { g.addNode(LineageNode.field("Record", "missing")) }
        assertThrows(OntologyValidationException::class.java) { g.addNode(LineageNode(NodeKind.FIELD, "Record")) }
        assertThrows(OntologyValidationException::class.java) { g.addNode(LineageNode(NodeKind.SOURCE, "s", "x")) }
        assertThrows(OntologyValidationException::class.java) { g.addNode(LineageNode.source("bad name!")) }
    }

    @Test
    fun directionAndCycleRulesHold() {
        assertThrows(OntologyValidationException::class.java) { g.addEdge(decode, src, "x") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(agent, record, "x") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(record, record, "x") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(record, decode, "x") }
        assertThrows(OntologyValidationException::class.java) { g.addEdge(record, agent, " ") }
        // duplicates are ignored, not double-counted
        assertNull(g.addEdge(src, decode, "system"))
        assertEquals(3, g.edges().size)
    }

    @Test
    fun rejectedEdgeLeavesNoOrphanNode() {
        val before = g.nodes()
        val fresh = LineageNode.transform("fresh_step")
        assertThrows(OntologyValidationException::class.java) { g.addEdge(fresh, LineageNode.objectType("Nope"), "x") }
        assertEquals(before, g.nodes())
        assertTrue(!g.contains(fresh))
    }

    @Test
    fun edgesCarryAuditTimestampAndActor() {
        val e = g.edges().first { it.to == size }
        assertEquals(Instant.ofEpochMilli(1_800_000_000_000), e.recordedAt)
        assertEquals("system", e.recordedBy)
        assertEquals("length of plaintext", e.note)
    }

    @Test
    fun metricWiringCoversPropertyAndFilterFields() {
        val m = g.recordMetric(
            GovernedMetric(
                "encrypted_bytes", "Record", Aggregation.SUM, "sizeBytes",
                filter = Filter.And(listOf(Filter.Eq("encrypted", true), Filter.Not(Filter.Eq("kind", "tmp")))),
            ),
            "metrics",
        )
        val up = g.upstream(m).nodes.map { it.key }.toSet()
        assertTrue(up.containsAll(listOf(record.key, size.key, kind.key, LineageNode.field("Record", "encrypted").key)))
        // provenance reaches back to the raw source through the transform
        assertTrue(src.key in up && decode.key in up)
    }

    @Test
    fun fieldLevelImpactOnlyFollowsThatField() {
        g.addEdge(size, LineageNode.metric("total_bytes"), "metrics")
        g.addEdge(kind, LineageNode.metric("kind_count"), "metrics")
        g.addEdge(LineageNode.metric("total_bytes"), agent, "agents")

        val bySize = g.impact(size)
        assertEquals(listOf("METRIC:total_bytes", agent.key), bySize.nodes.map { it.key })
        assertEquals(listOf(agent), bySize.consumers)
        assertEquals(listOf(size, LineageNode.metric("total_bytes"), agent), bySize.entries.last().path)

        val byKind = g.impact(kind)
        assertEquals(listOf("METRIC:kind_count"), byKind.nodes.map { it.key })
    }

    @Test
    fun objectTypeImpactIncludesItsFieldsDownstream() {
        g.addEdge(kind, LineageNode.metric("kind_count"), "metrics")
        g.addEdge(LineageNode.metric("kind_count"), agent, "agents")
        val r = g.impact(record)
        assertTrue(LineageNode.metric("kind_count") in r.nodes)
        assertEquals(listOf(agent), r.consumers)
        // the source change reaches everything
        val all = g.impact(src).nodes.toSet()
        assertTrue(all.containsAll(listOf(decode, record, size)))
    }

    @Test
    fun depthLimitIsEnforced() {
        val shallow = g.impact(src, maxDepth = 1)
        assertEquals(listOf(decode), shallow.nodes)
        assertThrows(OntologyValidationException::class.java) { g.impact(src, maxDepth = 0) }
        assertThrows(OntologyValidationException::class.java) { g.impact(src, maxDepth = 1000) }
        assertThrows(OntologyValidationException::class.java) { g.impact(LineageNode.source("unknown")) }
    }

    @Test
    fun jsonRoundTripKeepsGraphAndTimestamps() {
        g.addEdge(size, LineageNode.metric("total_bytes"), "metrics")
        g.addEdge(LineageNode.metric("total_bytes"), agent, "agents")
        val text = g.toJson()
        val back = LineageGraph.fromJson(text, o, clock)
        assertEquals(g.nodes(), back.nodes())
        assertEquals(g.edges(), back.edges())
        assertEquals(text, back.toJson())
        assertEquals(g.impact(src), back.impact(src))
    }

    @Test
    fun tamperedJsonIsRejected() {
        val text = g.toJson()
        // an edge that would loop back into the source
        val looped = text.replace(
            "\"edges\":[",
            "\"edges\":[{\"from\":\"OBJECT_TYPE:Record\",\"to\":\"TRANSFORM:inf5_open\",\"recordedAt\":1,\"recordedBy\":\"x\",\"note\":\"\"},",
        )
        assertThrows(OntologyValidationException::class.java) { LineageGraph.fromJson(looped, o) }
        // a node for a type the ontology does not have
        val ghost = text.replace("\"name\":\"Record\",\"field\":null", "\"name\":\"Ghost\",\"field\":null")
        assertThrows(OntologyValidationException::class.java) { LineageGraph.fromJson(ghost, o) }
        assertThrows(OntologyValidationException::class.java) {
            LineageGraph.fromJson(text.replace(LineageGraph.FORMAT, "other/9"), o)
        }
    }
}
