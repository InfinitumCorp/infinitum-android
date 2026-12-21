package com.infinitum.ontology.persist

import com.infinitum.ontology.action.ActionRequest
import com.infinitum.ontology.action.ActionStatus
import com.infinitum.ontology.action.AuditIntegrityException
import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.seed.InfinitumDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DomainPersistenceTest {
    private val owner = Principal("o", setOf(InfinitumDomain.ROLE_OWNER))
    private val agent = Principal("a", setOf(InfinitumDomain.ROLE_AGENT))

    private class MemStorage : OntologyStorage {
        val m = HashMap<String, ByteArray>()
        override fun read(name: String) = m[name]
        override fun write(name: String, bytes: ByteArray) { m[name] = bytes }
    }

    private fun populated(): InfinitumDomain {
        val d = InfinitumDomain.create()
        fun run(id: String, t: String? = null, lt: String? = null, params: Map<String, Any?> = emptyMap()) =
            assertTrue(d.executor.execute(owner, ActionRequest(id, t, lt, params)).ok)
        run("registerPurpose", params = mapOf("purposeId" to "token"))
        run("registerRecord", params = mapOf("recordId" to "r1", "purpose" to "token", "sizeBytes" to 70000, "sensitivity" to "high"))
        run("classifyRecord", "token", "r1")
        return d
    }

    @Test
    fun emptyStorageGivesFreshDomain() {
        val d = DomainPersistence(MemStorage()).load()
        assertEquals(0, d.executor.audit.size())
        assertNotNull(d.ontology.getObjectType(InfinitumDomain.RECORD))
    }

    @Test
    fun roundTripKeepsObjectsLinksAndAudit() {
        val s = MemStorage()
        val d = populated()
        // A denied agent write must also survive in the audit trail.
        val denied = d.executor.execute(agent, ActionRequest("purgeRecord", "r1", null, emptyMap()))
        assertTrue(!denied.ok)
        DomainPersistence(s).save(d)

        val r = DomainPersistence(s).load()
        assertEquals(d.executor.audit.size(), r.executor.audit.size())
        assertEquals(d.executor.audit.head(), r.executor.audit.head())
        r.executor.audit.verify()
        assertNotNull(r.store.get(InfinitumDomain.RECORD, "r1"))
        assertEquals(ActionStatus.DENIED, r.executor.audit.entries().last().status)
        // Restored domain is live: governed actions work and the chain keeps growing.
        val before = r.executor.audit.size()
        assertTrue(r.executor.execute(owner, ActionRequest("purgeRecord", "r1", null, emptyMap())).ok)
        assertNull(r.store.get(InfinitumDomain.RECORD, "r1"))
        assertEquals(before + 1, r.executor.audit.size())
        r.executor.audit.verify()
    }

    @Test
    fun restoredDomainKeepsMetricsAndLineage() {
        val s = MemStorage()
        DomainPersistence(s).save(populated())
        val r = DomainPersistence(s).load()
        assertTrue(r.metrics.all().isNotEmpty())
        assertTrue(r.lineage.toJson().isNotEmpty())
    }

    @Test
    fun tamperedAuditLogRefusesToLoad() {
        val s = MemStorage()
        DomainPersistence(s).save(populated())
        val text = String(s.m["domain-audit"]!!, Charsets.UTF_8).replace("registerPurpose", "registerPurposf")
        s.m["domain-audit"] = text.toByteArray(Charsets.UTF_8)
        try {
            DomainPersistence(s).load()
            fail("tampered audit log must not load")
        } catch (_: AuditIntegrityException) {
        }
    }

    @Test
    fun corruptedStoreSnapshotRefusesToLoad() {
        val s = MemStorage()
        DomainPersistence(s).save(populated())
        s.m["domain-objects"] = s.m["domain-objects"]!!.copyOf(40)
        try {
            DomainPersistence(s).load()
            fail("corrupt snapshot must not load")
        } catch (_: OntologyPersistenceException) {
        }
    }

    @Test
    fun namesMustBeSafeAndDistinct() {
        try { DomainPersistence(MemStorage(), "a", "a"); fail() } catch (_: IllegalArgumentException) {}
        try { DomainPersistence(MemStorage(), "../x", "b"); fail() } catch (_: IllegalArgumentException) {}
    }
}
