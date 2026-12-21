package com.infinitum.ontology.persist

import com.infinitum.ontology.action.Principal
import com.infinitum.ontology.seed.InfinitumDomain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** End to end: write through the agent surface, save, restore, and read the same data back. */
class RestoredDomainAgentTest {
    private val owner = Principal("o", setOf(InfinitumDomain.ROLE_OWNER))
    private val agent = Principal("a", setOf(InfinitumDomain.ROLE_AGENT))

    private class MemStorage : OntologyStorage {
        val m = HashMap<String, ByteArray>()
        override fun read(name: String) = m[name]
        override fun write(name: String, bytes: ByteArray) { m[name] = bytes }
    }

    private fun commit(d: InfinitumDomain, who: Principal, action: String, target: String?, params: Map<String, Any?>) =
        d.agent.call(who, "ontology_action_run", linkedMapOf(
            "action" to action, "target" to target, "params" to params, "dryRun" to false))

    @Test
    fun agentWritesSurviveSaveAndRestore() {
        val s = MemStorage()
        val d = InfinitumDomain.create()
        assertFalse(commit(d, owner, "registerPurpose", null, mapOf("purposeId" to "token")).isError)
        val reg = commit(d, owner, "registerRecord", null,
            mapOf("recordId" to "r1", "purpose" to "token", "sizeBytes" to 70000, "sensitivity" to "high"))
        assertFalse(reg.json, reg.isError)
        DomainPersistence(s).save(d)

        val r = DomainPersistence(s).load()
        val got = r.agent.call(agent, "ontology_get", mapOf("type" to InfinitumDomain.RECORD, "key" to "r1"))
        assertFalse(got.json, got.isError)
        assertTrue(got.json.contains("r1"))
        assertFalse("sensitivity column must stay hidden from agents", got.json.contains("high"))
        val agg = r.agent.call(agent, "ontology_aggregate", mapOf("metric" to "record_count"))
        assertFalse(agg.json, agg.isError)
        assertTrue(agg.json.contains("1"))

        // Agent writes are still refused and a dry run on the restored domain changes nothing.
        val before = r.executor.audit.size()
        commit(r, agent, "purgeRecord", "r1", emptyMap())
        assertNotNull(r.store.get(InfinitumDomain.RECORD, "r1"))
        r.executor.audit.verify()
        assertTrue(r.executor.audit.size() > before)
        r.agent.call(owner, "ontology_action_run", mapOf("action" to "purgeRecord", "target" to "r1"))
        assertNotNull(r.store.get(InfinitumDomain.RECORD, "r1"))
        assertFalse(commit(r, owner, "purgeRecord", "r1", emptyMap()).isError)
        assertNull(r.store.get(InfinitumDomain.RECORD, "r1"))
        r.executor.audit.verify()
    }
}
