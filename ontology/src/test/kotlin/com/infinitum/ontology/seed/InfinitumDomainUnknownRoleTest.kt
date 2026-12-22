package com.infinitum.ontology.seed

import com.infinitum.ontology.action.ActionRequest
import com.infinitum.ontology.action.ActionStatus
import com.infinitum.ontology.action.Principal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InfinitumDomainUnknownRoleTest {
    private val owner = Principal("o", setOf(InfinitumDomain.ROLE_OWNER))
    private val stranger = Principal("x", setOf("intruder"))
    private val noRoles = Principal("n", emptySet())

    @Test
    fun unknownRolesAreDeniedEverywhereOnTheAgentSurface() {
        val d = InfinitumDomain.create()
        assertTrue(d.executor.execute(owner, ActionRequest("registerVault", null, null, mapOf("vaultId" to "main", "provider" to "inf512"))).ok)
        for (p in listOf(stranger, noRoles)) {
            val s = d.agent.callJson(p, "ontology_search", """{"type":"${InfinitumDomain.VAULT}"}""")
            assertTrue(s.isError)
            assertTrue(s.json.contains("denied"))
            assertTrue(d.agent.callJson(p, "ontology_get", """{"type":"${InfinitumDomain.VAULT}","key":"main"}""").isError)
            assertFalse(d.agent.callJson(p, "ontology_describe", "").json.contains("main"))
        }
    }

    @Test
    fun deniedWritesByUnknownRolesLeaveDataAndExtendTheAuditChain() {
        val d = InfinitumDomain.create()
        val r = d.executor.execute(stranger, ActionRequest("registerVault", null, null, mapOf("vaultId" to "evil", "provider" to "inf512")))
        assertFalse(r.ok)
        assertEquals(ActionStatus.DENIED, r.status)
        assertTrue(d.store.all(InfinitumDomain.VAULT).isEmpty())
        assertTrue(d.executor.audit.entries().isNotEmpty())
        d.executor.audit.verify()
    }
}
