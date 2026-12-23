package com.infinitum.ontology.action

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.Filter
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ActionAuditCoverageTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC)
    private lateinit var o: Ontology
    private lateinit var store: ObjectStore
    private lateinit var actions: ActionRegistry
    private lateinit var policy: AccessPolicy
    private lateinit var ex: ActionExecutor

    private val alice = Principal("alice", setOf("owner"), mapOf("userId" to "u1"))
    private val bob = Principal("bob", setOf("owner"), mapOf("userId" to "u2"))
    private val admin = Principal("admin", setOf("admin"))
    private val agent = Principal("agent:assistant", setOf("agent"), mapOf("userId" to "u1"))

    @Before
    fun setUp() {
        o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Vault", 1,
                properties = linkedMapOf(
                    "vaultId" to PropertyType.STRING,
                    "ownerId" to PropertyType.STRING,
                    "label" to PropertyType.STRING,
                    "locked" to PropertyType.BOOLEAN,
                    "keyRef" to PropertyType.STRING,
                ),
                required = setOf("ownerId", "locked"),
            )
        )
        o.registerObjectType(
            ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING, "ownerId" to PropertyType.STRING))
        )
        o.registerLinkType(LinkType("holds", "Vault", "Record", Cardinality.ONE_TO_MANY))
        store = ObjectStore(o, clock)
        actions = ActionRegistry(o)
        policy = AccessPolicy(o)
        val ownerRow = RowRule("ownerId", "userId")
        policy.register(
            TypePolicy(
                "Vault", readRoles = setOf("owner", "admin", "agent"), writeRoles = setOf("owner", "admin", "agent"),
                rowRule = ownerRow, rowBypassRoles = setOf("admin"), columnRoles = mapOf("keyRef" to setOf("admin")),
            )
        )
        policy.register(TypePolicy("Record", setOf("owner", "admin", "agent"), setOf("owner", "admin", "agent"), ownerRow, setOf("admin")))
        actions.register(
            ActionType(
                "vault.create", "Vault", ActionKind.CREATE_OBJECT, setOf("owner", "admin"),
                listOf(
                    ActionParameter("vaultId", PropertyType.STRING),
                    ActionParameter("ownerId", PropertyType.STRING),
                    ActionParameter("label", PropertyType.STRING, required = false),
                    ActionParameter("locked", PropertyType.BOOLEAN),
                    ActionParameter("keyRef", PropertyType.STRING, required = false),
                ),
            )
        )
        actions.register(
            ActionType(
                "vault.rename", "Vault", ActionKind.MODIFY_OBJECT, setOf("owner", "agent"),
                listOf(ActionParameter("label", PropertyType.STRING)),
                precondition = Filter.Eq("locked", false),
            )
        )
        actions.register(
            ActionType(
                "vault.transfer", "Vault", ActionKind.MODIFY_OBJECT, setOf("owner", "admin"),
                listOf(ActionParameter("ownerId", PropertyType.STRING)),
            )
        )
        actions.register(ActionType("vault.delete", "Vault", ActionKind.DELETE_OBJECT, setOf("admin")))
        actions.register(ActionType("vault.hold", "Vault", ActionKind.CREATE_LINK, setOf("owner"), linkTypeId = "holds"))
        ex = ActionExecutor(store, actions, policy, AuditLog(), clock)
        store.upsert("Vault", mapOf("vaultId" to "v1", "ownerId" to "u1", "label" to "Main", "locked" to false, "keyRef" to "k-1"))
        store.upsert("Vault", mapOf("vaultId" to "v2", "ownerId" to "u2", "label" to "Bob", "locked" to true))
        store.upsert("Record", mapOf("recordId" to "r1", "ownerId" to "u1"))
        store.upsert("Record", mapOf("recordId" to "r2", "ownerId" to "u2"))
    }

    @Test
    fun everyRequestIsAuditedExactlyOnceIncludingDeniedAndDryRun() {
        val before = store.get("Vault", "v2")!!.properties
        val denied = ex.execute(alice, ActionRequest("vault.transfer", "v2", params = mapOf("ownerId" to "u1"), dryRun = true))
        assertEquals(ActionStatus.DENIED, denied.status)
        assertEquals(1, ex.audit.size())
        assertEquals(ActionStatus.DENIED, ex.audit.entries().single().status)
        assertEquals(before, store.get("Vault", "v2")!!.properties)
        ex.execute(agent, ActionRequest("vault.rename", "v1", params = mapOf("label" to "Agent")))
        ex.execute(agent, ActionRequest("vault.delete", "v1"))
        assertEquals(3, ex.audit.size())
        assertEquals(listOf(1L, 2L, 3L), ex.audit.entries().map { it.seq })
        assertEquals(ActionStatus.DENIED, ex.audit.entries().last().status)
        assertTrue(store.get("Vault", "v1") != null)
        ex.audit.verify()
    }
}
