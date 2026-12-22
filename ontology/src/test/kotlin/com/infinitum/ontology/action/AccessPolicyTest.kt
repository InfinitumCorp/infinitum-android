package com.infinitum.ontology.action

import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

class AccessPolicyTest {
    private lateinit var policy: AccessPolicy
    private val owner = Principal("alice", setOf("owner"), mapOf("userId" to "u1"))
    private val admin = Principal("root", setOf("admin"))
    private val noAttr = Principal("eve", setOf("owner"))

    private fun obj(ownerId: String) = OntologyObject(
        "Vault", "v1", 1,
        linkedMapOf("vaultId" to "v1", "ownerId" to ownerId, "keyRef" to "secret"),
        Instant.parse("2026-12-22T00:00:00Z"),
    )

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Vault", 1,
                properties = linkedMapOf(
                    "vaultId" to PropertyType.STRING,
                    "ownerId" to PropertyType.STRING,
                    "keyRef" to PropertyType.STRING,
                ),
            )
        )
        policy = AccessPolicy(o)
        policy.register(
            TypePolicy(
                "Vault", setOf("owner", "admin"), setOf("admin"),
                RowRule("ownerId", "userId"), setOf("admin"), mapOf("keyRef" to setOf("admin")),
            )
        )
    }

    @Test fun unknownTypeIsDefaultDenied() {
        assertFalse(policy.checkTypeRead(owner, "Nope").allowed)
        assertFalse(policy.checkTypeWrite(owner, "Nope").allowed)
        assertFalse(policy.checkRow(owner, "Nope", emptyMap()).allowed)
        assertFalse(policy.checkColumns(owner, "Nope", listOf("x")).allowed)
    }

    @Test fun rbacSeparatesReadAndWrite() {
        assertTrue(policy.checkTypeRead(owner, "Vault").allowed)
        val w = policy.checkTypeWrite(owner, "Vault")
        assertFalse(w.allowed)
        assertNotNull(w.reason)
        assertTrue(policy.checkTypeWrite(admin, "Vault").allowed)
    }

    @Test fun rowRuleMatchesAttributeAndBypass() {
        assertTrue(policy.checkRow(owner, "Vault", mapOf("ownerId" to "u1")).allowed)
        assertFalse(policy.checkRow(owner, "Vault", mapOf("ownerId" to "u2")).allowed)
        assertFalse(policy.checkRow(owner, "Vault", emptyMap()).allowed)
        assertFalse(policy.checkRow(noAttr, "Vault", mapOf("ownerId" to "u1")).allowed)
        assertTrue(policy.checkRow(admin, "Vault", mapOf("ownerId" to "u2")).allowed)
    }

    @Test fun columnCheckRefusesRestrictedColumns() {
        assertTrue(policy.checkColumns(owner, "Vault", listOf("ownerId")).allowed)
        assertFalse(policy.checkColumns(owner, "Vault", listOf("ownerId", "keyRef")).allowed)
        assertTrue(policy.checkColumns(admin, "Vault", listOf("keyRef")).allowed)
    }

    @Test fun maskHidesColumnsAndOutOfScopeRows() {
        val seen = policy.mask(owner, obj("u1"))!!
        assertFalse("keyRef" in seen.properties)
        assertEquals("u1", seen.properties["ownerId"])
        assertNull(policy.mask(owner, obj("u2")))
        assertNull(policy.mask(noAttr, obj("u1")))
        assertTrue("keyRef" in policy.mask(admin, obj("u2"))!!.properties)
        assertNull(policy.mask(Principal("x", setOf("guest")), obj("u1")))
    }

    @Test fun registrationValidatesAgainstOntology() {
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Ghost", setOf("a"), setOf("a")))
        }
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Vault", setOf("a"), setOf("a"), RowRule("ownerId", " ")))
        }
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Vault", setOf("a"), setOf("a"), columnRoles = mapOf("vaultId" to setOf("a"))))
        }
        assertThrows(OntologyValidationException::class.java) {
            policy.register(TypePolicy("Vault", setOf("a"), setOf("a"), columnRoles = mapOf("zzz" to setOf("a"))))
        }
    }

    @Test fun principalRequiresId() {
        assertThrows(IllegalArgumentException::class.java) { Principal(" ", setOf("a")) }
    }
}
