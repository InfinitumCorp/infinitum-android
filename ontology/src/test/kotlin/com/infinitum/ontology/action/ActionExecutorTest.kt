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

class ActionExecutorTest {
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
    fun registryRejectsBadActionTypes() {
        assertThrows(OntologyValidationException::class.java) {
            actions.register(ActionType("x", "Nope", ActionKind.DELETE_OBJECT, setOf("a")))
        }
        assertThrows(OntologyValidationException::class.java) { // parameter typed wrongly
            actions.register(ActionType("x", "Vault", ActionKind.MODIFY_OBJECT, setOf("a"), listOf(ActionParameter("locked", PropertyType.STRING))))
        }
        assertThrows(OntologyValidationException::class.java) { // modify may not touch the primary key
            actions.register(ActionType("x", "Vault", ActionKind.MODIFY_OBJECT, setOf("a"), listOf(ActionParameter("vaultId", PropertyType.STRING))))
        }
        assertThrows(OntologyValidationException::class.java) { // create without the primary key
            actions.register(ActionType("x", "Vault", ActionKind.CREATE_OBJECT, setOf("a"), listOf(ActionParameter("ownerId", PropertyType.STRING))))
        }
        assertThrows(OntologyValidationException::class.java) { // link type starts elsewhere
            actions.register(ActionType("x", "Record", ActionKind.CREATE_LINK, setOf("a"), linkTypeId = "holds"))
        }
        assertThrows(OntologyValidationException::class.java) { // no roles
            actions.register(ActionType("x", "Vault", ActionKind.DELETE_OBJECT, emptySet()))
        }
        assertThrows(OntologyValidationException::class.java) { // precondition on unknown property
            actions.register(ActionType("x", "Vault", ActionKind.DELETE_OBJECT, setOf("a"), precondition = Filter.Eq("nope", 1)))
        }
        assertThrows(OntologyValidationException::class.java) { // changing an action needs a version bump
            actions.register(ActionType("vault.delete", "Vault", ActionKind.DELETE_OBJECT, setOf("admin", "owner")))
        }
        actions.register(ActionType("vault.delete", "Vault", ActionKind.DELETE_OBJECT, setOf("admin", "owner"), version = 2))
        assertEquals(2, actions.versionHistory("vault.delete").size)
    }

    @Test
    fun commitsValidModifyAndAudits() {
        val r = ex.execute(alice, ActionRequest("vault.rename", target = "v1", params = mapOf("label" to "Home")))
        assertEquals(ActionStatus.COMMITTED, r.status)
        assertEquals(setOf("label"), r.plan!!.changedProperties)
        assertEquals("Home", store.get("Vault", "v1")!!.properties["label"])
        assertEquals(1L, r.audit.seq)
        assertEquals("alice", r.audit.actor)
        assertEquals(clock.instant(), r.audit.at)
    }

    @Test
    fun dryRunReturnsPlanWithoutWriting() {
        val r = ex.execute(alice, ActionRequest("vault.rename", "v1", params = mapOf("label" to "Draft"), dryRun = true))
        assertEquals(ActionStatus.DRY_RUN, r.status)
        assertEquals("Main", r.plan!!.before!!["label"])
        assertEquals("Draft", r.plan!!.after!!["label"])
        assertEquals("Main", store.get("Vault", "v1")!!.properties["label"])
        val c = ex.execute(alice, ActionRequest("vault.create", params = mapOf("vaultId" to "v9", "ownerId" to "u1", "locked" to false), dryRun = true))
        assertEquals(ActionStatus.DRY_RUN, c.status)
        assertNull(store.get("Vault", "v9"))
        // A dry run still runs every check: a write the store would reject fails as INVALID.
        val bad = ex.execute(admin, ActionRequest("vault.delete", "nope", dryRun = true))
        assertEquals(ActionStatus.INVALID, bad.status)
        assertEquals(3, ex.audit.size())
    }

    @Test
    fun rbacDeniesActionAndTypeRoles() {
        val r = ex.execute(alice, ActionRequest("vault.delete", "v1"))
        assertEquals(ActionStatus.DENIED, r.status)
        assertTrue(store.get("Vault", "v1") != null)
        // Role on the action but not on the type policy is also denied.
        policy.register(TypePolicy("Vault", setOf("owner"), writeRoles = setOf("admin")))
        assertEquals(ActionStatus.DENIED, ex.execute(alice, ActionRequest("vault.rename", "v1", params = mapOf("label" to "x"))).status)
        // Default deny: a type with no policy cannot be acted on at all.
        o.registerObjectType(ObjectType("Loose", 1, properties = linkedMapOf("id" to PropertyType.STRING)))
        actions.register(ActionType("loose.make", "Loose", ActionKind.CREATE_OBJECT, setOf("admin"), listOf(ActionParameter("id", PropertyType.STRING))))
        assertEquals(ActionStatus.DENIED, ex.execute(admin, ActionRequest("loose.make", params = mapOf("id" to "a"))).status)
    }

    @Test
    fun rowPolicyBlocksOtherUsersRowsAndScopeEscapes() {
        val r = ex.execute(alice, ActionRequest("vault.transfer", "v2", params = mapOf("ownerId" to "u1")))
        assertEquals(ActionStatus.DENIED, r.status)
        assertEquals("u2", store.get("Vault", "v2")!!.properties["ownerId"])
        // Alice may not push her own row out of her scope either.
        assertEquals(ActionStatus.DENIED, ex.execute(alice, ActionRequest("vault.transfer", "v1", params = mapOf("ownerId" to "u2"))).status)
        // Nor create rows for someone else.
        assertEquals(
            ActionStatus.DENIED,
            ex.execute(alice, ActionRequest("vault.create", params = mapOf("vaultId" to "v3", "ownerId" to "u2", "locked" to false))).status,
        )
        // Admin bypasses the row rule.
        assertEquals(ActionStatus.COMMITTED, ex.execute(admin, ActionRequest("vault.transfer", "v2", params = mapOf("ownerId" to "u1"))).status)
        // Missing principal attribute -> no rows in scope.
        val anon = Principal("anon", setOf("owner"))
        assertEquals(ActionStatus.DENIED, ex.execute(anon, ActionRequest("vault.rename", "v1", params = mapOf("label" to "x"))).status)
    }

    @Test
    fun columnPolicyBlocksRestrictedWritesAndMasksReads() {
        val r = ex.execute(alice, ActionRequest("vault.create", params = mapOf("vaultId" to "v3", "ownerId" to "u1", "locked" to false, "keyRef" to "k")))
        assertEquals(ActionStatus.DENIED, r.status)
        assertTrue(r.reason!!.contains("keyRef"))
        assertEquals(ActionStatus.COMMITTED, ex.execute(alice, ActionRequest("vault.create", params = mapOf("vaultId" to "v3", "ownerId" to "u1", "locked" to false))).status)

        val seen = ex.read(alice, "Vault")
        assertEquals(listOf("v1", "v3"), seen.map { it.key })
        assertFalse(seen.any { "keyRef" in it.properties })
        assertEquals("k-1", ex.read(admin, "Vault").first { it.key == "v1" }.properties["keyRef"])
        assertEquals(listOf("v1"), ex.read(agent, "Vault", Filter.Eq("label", "Main")).map { it.key })
        // Filtering on a hidden column would leak it, so it is refused.
        assertThrows(SecurityException::class.java) { ex.read(alice, "Vault", Filter.Eq("keyRef", "k-1")) }
        assertThrows(SecurityException::class.java) { ex.read(Principal("x", setOf("guest")), "Vault") }
        // Deleting a row with a restricted column needs that column's role (admin has it).
        assertEquals(ActionStatus.COMMITTED, ex.execute(admin, ActionRequest("vault.delete", "v1")).status)
    }

    @Test
    fun parameterAndPreconditionValidation() {
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("vault.rename", "v1", params = mapOf("label" to 5))).status)
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("vault.rename", "v1", params = mapOf("label" to "a", "extra" to 1))).status)
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("vault.rename", "v1")).status)
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("vault.rename", params = mapOf("label" to "a"))).status)
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("no.such")).status)
        // v2 is locked, so the rename precondition fails (checked before row policy, still not applied).
        val locked = ex.execute(bob, ActionRequest("vault.rename", "v2", params = mapOf("label" to "x")))
        assertEquals(ActionStatus.INVALID, locked.status)
        assertTrue(locked.reason!!.contains("precondition"))
        assertEquals("Bob", store.get("Vault", "v2")!!.properties["label"])
        assertEquals(6, ex.audit.size())
        assertTrue(ex.audit.entries().all { it.status == ActionStatus.INVALID })
    }

    @Test
    fun linkActionsCheckBothEndsAndCardinality() {
        assertEquals(ActionStatus.COMMITTED, ex.execute(alice, ActionRequest("vault.hold", "v1", linkTarget = "r1")).status)
        assertTrue(store.hasLink("holds", "v1", "r1"))
        // r2 belongs to bob: alice cannot link it, even from her own vault.
        assertEquals(ActionStatus.DENIED, ex.execute(alice, ActionRequest("vault.hold", "v1", linkTarget = "r2")).status)
        // Duplicate link is refused by the store's checks.
        assertEquals(ActionStatus.INVALID, ex.execute(alice, ActionRequest("vault.hold", "v1", linkTarget = "r1", dryRun = true)).status)
        assertEquals("v1->r1", ex.audit.entries().first().target)
    }

    @Test
    fun auditLogIsHashChainedAndTamperEvident() {
        ex.execute(alice, ActionRequest("vault.rename", "v1", params = mapOf("label" to "A")))
        ex.execute(alice, ActionRequest("vault.delete", "v1"))
        ex.execute(admin, ActionRequest("vault.transfer", "v2", params = mapOf("ownerId" to "u3"), dryRun = true))
        val log = ex.audit
        log.verify()
        val e = log.entries()
        assertEquals(AuditLog.GENESIS, e[0].prevHash)
        assertEquals(e[0].hash, e[1].prevHash)
        assertEquals(e[1].hash, e[2].prevHash)
        assertEquals(log.head(), e[2].hash)
        assertNotEquals(e[0].hash, e[1].hash)
        // Entries are read-only and the returned list is a copy.
        assertThrows(UnsupportedOperationException::class.java) { (e[0].params as MutableMap<String, Any?>)["label"] = "B" }
        (e as MutableList<AuditEntry>).clear()
        assertEquals(3, log.size())

        val json = log.toJson()
        val back = AuditLog.fromJson(json)
        assertEquals(log.head(), back.head())
        assertEquals(3, back.size())
        // Appending after reload keeps chaining from the stored head.
        val next = back.append(clock.instant(), "admin", "x", null, emptyMap(), ActionStatus.DENIED, "d")
        assertEquals(log.head(), next.prevHash)
        back.verify()

        // Any edit is detected on load.
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(json.replace("\"alice\"", "\"mallory\"")) }
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(json.replace("\"COMMITTED\"", "\"DENIED\"")) }
        // Dropping the first entry breaks seq/prevHash.
        val doc = com.infinitum.ontology.persist.Json.parse(json) as Map<*, *>
        val dropped = linkedMapOf("format" to AuditLog.FORMAT, "entries" to (doc["entries"] as List<*>).drop(1))
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson(com.infinitum.ontology.persist.Json.write(dropped)) }
        assertThrows(AuditIntegrityException::class.java) { AuditLog.fromJson("{\"format\":\"other\",\"entries\":[]}") }
    }

    @Test
    fun policyRegistrationIsValidated() {
        assertThrows(OntologyValidationException::class.java) { policy.register(TypePolicy("Nope", setOf("a"), setOf("a"))) }
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Vault", setOf("a"), setOf("a"), rowRule = RowRule("nope", "userId")))
        }
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Vault", setOf("a"), setOf("a"), columnRoles = mapOf("vaultId" to setOf("admin"))))
        }
    }
}
