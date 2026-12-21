package com.infinitum.ontology.seed

import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.action.ActionRequest
import com.infinitum.ontology.action.ActionStatus
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.lineage.LineageNode
import com.infinitum.ontology.lineage.NodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InfinitumDomainTest {
    private val owner = Principal("o", setOf(InfinitumDomain.ROLE_OWNER))
    private val agent = Principal("a", setOf(InfinitumDomain.ROLE_AGENT))

    private fun seeded(): InfinitumDomain {
        val d = InfinitumDomain.create()
        fun run(p: Principal, id: String, t: String? = null, lt: String? = null, params: Map<String, Any?> = emptyMap()) =
            d.executor.execute(p, ActionRequest(id, t, lt, params))
        assertTrue(run(owner, "registerVault", params = mapOf("vaultId" to "main", "provider" to "inf512")).ok)
        assertTrue(run(owner, "registerPurpose", params = mapOf("purposeId" to "token", "retentionDays" to 30)).ok)
        assertTrue(run(owner, "registerRecord", params = mapOf("recordId" to "r1", "purpose" to "token", "sizeBytes" to 100, "sensitivity" to "high")).ok)
        assertTrue(run(owner, "registerRecord", params = mapOf("recordId" to "r2", "purpose" to "token", "sizeBytes" to 70000, "sensitivity" to "low")).ok)
        assertTrue(run(owner, "sealUnderVault", "main", "r1").ok)
        assertTrue(run(owner, "classifyRecord", "token", "r1").ok)
        return d
    }

    @Test
    fun modelsTheAppsCryptoRecordDomain() {
        val d = InfinitumDomain.create()
        assertEquals(
            setOf(InfinitumDomain.VAULT, InfinitumDomain.RECORD, InfinitumDomain.PURPOSE),
            d.ontology.objectTypes().map { it.id }.toSet(),
        )
        assertEquals(PropertyType.INTEGER, d.ontology.getObjectType(InfinitumDomain.RECORD)!!.properties["sizeBytes"])
        // no key-material or content columns exist at all
        assertFalse(d.ontology.getObjectType(InfinitumDomain.VAULT)!!.properties.keys.any { it.contains("key", true) && it != "provider" })
    }

    @Test
    fun governedMetricsComputeOverSeededData() {
        val d = seeded()
        fun value(id: String) = d.query.aggregate(owner, id).rows.single().value
        assertEquals(2.0, value("record_count")!!, 0.0)
        assertEquals(70100.0, value("record_bytes_total")!!, 0.0)
        assertEquals(1.0, value("large_record_count")!!, 0.0)
    }

    @Test
    fun agentCannotWriteOrSeeSensitivity() {
        val d = seeded()
        val denied = d.executor.execute(agent, ActionRequest("purgeRecord", "r1"))
        assertEquals(ActionStatus.DENIED, denied.status)
        assertNotNull(d.store.get(InfinitumDomain.RECORD, "r1"))
        val seen = d.query.getObject(agent, InfinitumDomain.RECORD, "r1")!!
        assertFalse(seen.properties.containsKey("sensitivity"))
        assertEquals("high", d.query.getObject(owner, InfinitumDomain.RECORD, "r1")!!.properties["sensitivity"])
    }

    @Test
    fun linksTraverseAndDryRunDoesNotWrite() {
        val d = seeded()
        val reach = d.query.traverse(owner, InfinitumDomain.VAULT, "main", 2)
        assertEquals(setOf("r1", "token"), reach.map { it.target.key }.toSet())
        val dry = d.executor.execute(owner, ActionRequest("purgeRecord", "r1", dryRun = true))
        assertEquals(ActionStatus.DRY_RUN, dry.status)
        assertNotNull(d.store.get(InfinitumDomain.RECORD, "r1"))
        assertTrue(d.executor.execute(owner, ActionRequest("purgeRecord", "r1")).ok)
        assertNull(d.store.get(InfinitumDomain.RECORD, "r1"))
        d.executor.audit.verify()
    }

    @Test
    fun lineageShowsImpactOfRecordSizeOnMetricsAndAgent() {
        val d = seeded()
        val impact = d.lineage.impact(LineageNode.field(InfinitumDomain.RECORD, "sizeBytes"))
        val metricIds = impact.ofKind(NodeKind.METRIC).map { it.name }.toSet()
        assertEquals(setOf("record_bytes_total", "large_record_count"), metricIds)
        assertTrue(impact.ofKind(NodeKind.CONSUMER).any { it.name == "ontology-agent" })
        val up = d.lineage.upstream(LineageNode.metric("record_count"))
        assertTrue(up.ofKind(NodeKind.SOURCE).any { it.name == "EncryptedRecordStore" })
    }

    @Test
    fun agentToolSurfaceServesTheDomain() {
        val d = seeded()
        val r = d.agent.call(agent, "ontology_aggregate", mapOf("metric" to "record_count"))
        assertFalse(r.json, r.isError)
        assertTrue(r.json.contains("2"))
        val rpc = d.agent.handleRpc(agent, """{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")
        assertTrue(rpc.contains("ontology_search"))
    }
}
