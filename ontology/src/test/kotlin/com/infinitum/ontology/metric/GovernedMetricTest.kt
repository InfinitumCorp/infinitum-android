package com.infinitum.ontology.metric

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class GovernedMetricTest {
    private lateinit var o: Ontology
    private lateinit var s: ObjectStore
    private lateinit var m: GovernedMetricRegistry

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
                    "createdAt" to PropertyType.TIMESTAMP,
                ),
            )
        )
        s = ObjectStore(o)
        m = GovernedMetricRegistry(o)
        fun rec(id: String, kind: String, size: Long?, enc: Boolean, at: Long) =
            s.upsert("Record", mapOf("recordId" to id, "kind" to kind, "sizeBytes" to size, "encrypted" to enc, "createdAt" to at))
        rec("r1", "note", 100, true, 1_000)
        rec("r2", "note", 300, true, 2_000)
        rec("r3", "photo", 5_000, false, 3_000)
        rec("r4", "photo", null, true, 4_000)
        rec("r5", "audio", 700, true, 5_000)
    }

    @Test
    fun countSumAvgMinMaxWithoutGroups() {
        m.register(GovernedMetric("record_count", "Record", Aggregation.COUNT))
        m.register(GovernedMetric("total_bytes", "Record", Aggregation.SUM, "sizeBytes"))
        m.register(GovernedMetric("avg_bytes", "Record", Aggregation.AVG, "sizeBytes"))
        m.register(GovernedMetric("largest", "Record", Aggregation.MAX, "sizeBytes"))
        m.register(GovernedMetric("first_at", "Record", Aggregation.MIN, "createdAt"))
        m.register(GovernedMetric("kinds", "Record", Aggregation.COUNT_DISTINCT, "kind"))

        assertEquals(5.0, m.evaluate(s, "record_count").rows.single().value!!, 0.0)
        assertEquals(6100.0, m.evaluate(s, "total_bytes").rows.single().value!!, 0.0)
        // null sizes are skipped, not treated as zero
        assertEquals(1525.0, m.evaluate(s, "avg_bytes").rows.single().value!!, 0.0)
        assertEquals(5000.0, m.evaluate(s, "largest").rows.single().value!!, 0.0)
        assertEquals(1000.0, m.evaluate(s, "first_at").rows.single().value!!, 0.0)
        assertEquals(3.0, m.evaluate(s, "kinds").rows.single().value!!, 0.0)
    }

    @Test
    fun groupByIsSortedAndFiltered() {
        m.register(
            GovernedMetric(
                "encrypted_bytes", "Record", Aggregation.SUM, "sizeBytes",
                filter = Filter.Eq("encrypted", true),
            )
        )
        val r = m.evaluate(s, "encrypted_bytes", listOf("kind"))
        assertEquals(listOf("audio", "note", "photo"), r.rows.map { it.group["kind"] })
        assertEquals(listOf(700.0, 400.0, 0.0), r.rows.map { it.value })
        assertEquals(listOf(1, 2, 1), r.rows.map { it.count })
    }

    @Test
    fun multiKeyGroupByAndCompareFilter() {
        m.register(
            GovernedMetric(
                "late_records", "Record", Aggregation.COUNT,
                filter = Filter.Compare("createdAt", Filter.Op.GTE, 3_000L),
            )
        )
        val r = m.evaluate(s, "late_records", listOf("kind", "encrypted"))
        assertEquals(3, r.rows.size)
        assertEquals(mapOf("kind" to "audio", "encrypted" to true), r.rows[0].group)
        assertEquals(mapOf("kind" to "photo", "encrypted" to false), r.rows[1].group)
        assertEquals(mapOf("kind" to "photo", "encrypted" to true), r.rows[2].group)
    }

    @Test
    fun emptyInputGivesZeroCountAndNullAverage() {
        m.register(GovernedMetric("audio_avg", "Record", Aggregation.AVG, "sizeBytes", Filter.Eq("kind", "video")))
        m.register(GovernedMetric("video_count", "Record", Aggregation.COUNT, filter = Filter.Eq("kind", "video")))
        assertNull(m.evaluate(s, "audio_avg").rows.single().value)
        assertEquals(0.0, m.evaluate(s, "video_count").rows.single().value!!, 0.0)
        m.evaluate(s, "video_count", listOf("kind")).also { assertEquals(0, it.rows.size) }
    }

    @Test
    fun registrationIsValidatedAgainstOntology() {
        fun bad(metric: GovernedMetric) = assertThrows(OntologyValidationException::class.java) { m.register(metric) }
        bad(GovernedMetric("x", "Missing", Aggregation.COUNT))
        bad(GovernedMetric("x", "Record", Aggregation.SUM))
        bad(GovernedMetric("x", "Record", Aggregation.SUM, "kind"))
        bad(GovernedMetric("x", "Record", Aggregation.AVG, "nope"))
        bad(GovernedMetric("x", "Record", Aggregation.MAX, "encrypted"))
        bad(GovernedMetric("x", "Record", Aggregation.COUNT, "kind"))
        bad(GovernedMetric("x", "Record", Aggregation.COUNT, filter = Filter.Eq("sizeBytes", "big")))
        bad(GovernedMetric("x", "Record", Aggregation.COUNT, filter = Filter.Compare("encrypted", Filter.Op.GT, true)))
        bad(GovernedMetric("Bad-Id", "Record", Aggregation.COUNT))
        bad(GovernedMetric("x", "Record", Aggregation.COUNT, version = 0))
        assertThrows(OntologyValidationException::class.java) {
            m.register(GovernedMetric("ok", "Record", Aggregation.COUNT))
            m.evaluate(s, "ok", listOf("nope"))
        }
    }

    @Test
    fun oneCanonicalDefinitionPerIdWithVersionHistory() {
        m.register(GovernedMetric("bytes", "Record", Aggregation.SUM, "sizeBytes"))
        assertThrows(OntologyValidationException::class.java) {
            m.register(GovernedMetric("bytes", "Record", Aggregation.MAX, "sizeBytes"))
        }
        m.register(GovernedMetric("bytes", "Record", Aggregation.SUM, "sizeBytes", Filter.Eq("encrypted", true), version = 2))
        assertEquals(2, m.get("bytes")!!.version)
        assertEquals(listOf(1, 2), m.versionHistory("bytes").map { it.version })
        assertEquals(2, m.evaluate(s, "bytes").version)
    }

    @Test
    fun deprecatedTypeCannotGetNewMetrics() {
        o.deprecateObjectType("Record", "replaced")
        assertThrows(OntologyValidationException::class.java) {
            m.register(GovernedMetric("record_count", "Record", Aggregation.COUNT))
        }
    }

    @Test
    fun filterCombinators() {
        val f = Filter.And(
            listOf(
                Filter.Or(listOf(Filter.In("kind", setOf("note", "audio")), Filter.IsNull("sizeBytes"))),
                Filter.Not(Filter.Compare("sizeBytes", Filter.Op.GT, 500)),
            )
        )
        f.validate(o.getObjectType("Record")!!)
        // r1, r2 (notes <= 500) and r4 (null size: GT false -> NOT true); r5 is 700
        assertEquals(listOf("r1", "r2", "r4"), s.all("Record").filter(f::matches).map { it.key })
        // Int filter value matches Long property value
        assertEquals(listOf("r2"), s.all("Record").filter(Filter.Eq("sizeBytes", 300)::matches).map { it.key })
        assertEquals(4, s.all("Record").filter(Filter.Ne("kind", "audio")::matches).size)
    }

    @Test
    fun scopedEvaluationAppliesMetricFilterToCallerRowsOnly() {
        m.register(GovernedMetric("enc_bytes", "Record", Aggregation.SUM, "sizeBytes", Filter.Eq("encrypted", true)))
        val visible = s.all("Record").filter { it.key in setOf("r1", "r3", "r5") }
        // r3 is unencrypted so the metric filter drops it; r2/r4 are outside the caller's scope
        val r = m.evaluateScoped("enc_bytes", emptyList(), visible)
        assertEquals(800.0, r.rows.single().value!!, 0.0)
        assertEquals(2, r.rows.single().count)
        assertEquals(6100.0 - 5000.0, m.evaluate(s, "enc_bytes").rows.single().value!!, 0.0)
        assertThrows(OntologyValidationException::class.java) { m.evaluateScoped("nope", emptyList(), visible) }
        assertThrows(OntologyValidationException::class.java) { m.evaluateScoped("enc_bytes", listOf("kind", "kind"), visible) }
    }
}
