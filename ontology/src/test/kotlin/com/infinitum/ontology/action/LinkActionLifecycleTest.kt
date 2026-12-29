package com.infinitum.ontology.action

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class LinkActionLifecycleTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T01:00:00Z"), ZoneOffset.UTC)
    private lateinit var store: ObjectStore
    private lateinit var ex: ActionExecutor
    private val owner = Principal("alice", setOf("owner"))

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(ObjectType("Vault", 1, properties = linkedMapOf("vaultId" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("holds", "Vault", "Record", Cardinality.ONE_TO_MANY))
        store = ObjectStore(o, clock)
        val actions = ActionRegistry(o)
        val policy = AccessPolicy(o)
        policy.register(TypePolicy("Vault", setOf("owner"), setOf("owner")))
        policy.register(TypePolicy("Record", setOf("owner"), setOf("owner")))
        actions.register(ActionType("vault.hold", "Vault", ActionKind.CREATE_LINK, setOf("owner"), linkTypeId = "holds"))
        actions.register(ActionType("vault.release", "Vault", ActionKind.DELETE_LINK, setOf("owner"), linkTypeId = "holds"))
        actions.register(ActionType("vault.delete", "Vault", ActionKind.DELETE_OBJECT, setOf("owner")))
        ex = ActionExecutor(store, actions, policy, AuditLog(), clock)
        store.upsert("Vault", mapOf("vaultId" to "v1"))
        store.upsert("Record", mapOf("recordId" to "r1"))
    }

    private fun run(id: String, dry: Boolean = false, to: String? = "r1", target: String? = "v1") =
        ex.execute(owner, ActionRequest(id, target = target, linkTarget = to, dryRun = dry))

    @Test
    fun dryRunLinkChangesNothingThenCommitLinks() {
        assertEquals(ActionStatus.DRY_RUN, run("vault.hold", dry = true).status)
        assertFalse(store.hasLink("holds", "v1", "r1"))
        assertEquals(ActionStatus.COMMITTED, run("vault.hold").status)
        assertTrue(store.hasLink("holds", "v1", "r1"))
    }

    @Test
    fun releaseRemovesLinkAndSecondReleaseIsInvalid() {
        run("vault.hold")
        assertEquals(ActionStatus.COMMITTED, run("vault.release").status)
        assertFalse(store.hasLink("holds", "v1", "r1"))
        assertEquals(ActionStatus.INVALID, run("vault.release").status)
    }

    @Test
    fun linkActionNeedsExistingEndpointsAndTarget() {
        assertEquals(ActionStatus.INVALID, run("vault.hold", to = "nope").status)
        assertEquals(ActionStatus.INVALID, run("vault.hold", to = null).status)
        assertEquals(ActionStatus.INVALID, run("vault.hold", target = "nope").status)
        assertEquals(ActionStatus.INVALID, run("vault.hold", target = null).status)
        assertFalse(store.hasLink("holds", "v1", "r1"))
    }

    @Test
    fun deleteActionRemovesObjectAndItsLinks() {
        run("vault.hold")
        assertEquals(ActionStatus.COMMITTED, ex.execute(owner, ActionRequest("vault.delete", target = "v1")).status)
        assertNull(store.get("Vault", "v1"))
        assertFalse(store.hasLink("holds", "v1", "r1"))
        assertEquals(ActionStatus.INVALID, ex.execute(owner, ActionRequest("vault.delete", target = "v1")).status)
        assertEquals(3, ex.audit.entries().size)
    }
}
