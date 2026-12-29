package com.infinitum.ontology.lineage

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LineageMetricFilterFieldsTest {
    private lateinit var g: LineageGraph

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Item", 1,
                properties = linkedMapOf(
                    "itemId" to PropertyType.STRING, "price" to PropertyType.DOUBLE,
                    "kind" to PropertyType.STRING, "size" to PropertyType.INTEGER, "note" to PropertyType.STRING,
                ),
            )
        )
        g = LineageGraph(o)
    }

    private fun metric() = GovernedMetric(
        id = "total_price", objectType = "Item", aggregation = Aggregation.SUM, property = "price",
        filter = Filter.And(
            listOf(
                Filter.Or(listOf(Filter.Eq("kind", "a"), Filter.In("kind", setOf("b", "c")))),
                Filter.Not(Filter.IsNull("note")),
                Filter.Compare("size", Filter.Op.GT, 1),
            )
        ),
    )

    @Test
    fun everyFieldReadByMetricAndFilterIsUpstreamExactlyOnce() {
        val m = g.recordMetric(metric(), "system")
        val fields = g.upstream(m).ofKind(NodeKind.FIELD).mapNotNull { it.field }.sorted()
        assertEquals(listOf("kind", "note", "price", "size"), fields)
        // 1 object-type edge + 4 distinct field edges; 'kind' appears twice in the filter but is wired once
        assertEquals(5, g.edges().size)
    }

    @Test
    fun recordingTwiceAddsNoEdgesAndFilterFieldImpactReachesMetric() {
        val m = g.recordMetric(metric(), "system")
        g.recordMetric(metric(), "system")
        assertEquals(5, g.edges().size)
        assertTrue(m in g.impact(LineageNode.field("Item", "note")).nodes)
        assertTrue(m in g.impact(LineageNode.objectType("Item")).nodes)
        g.addNode(LineageNode.field("Item", "itemId"))
        assertTrue(g.impact(LineageNode.field("Item", "itemId")).nodes.isEmpty())
    }
}
