package com.infinitum.ontology.action

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class AccessPolicyRegistrationTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC)
    private lateinit var store: ObjectStore
    private lateinit var policy: AccessPolicy

    @Before
    fun setUp() {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Doc", 1, properties = linkedMapOf("docId" to PropertyType.STRING, "owner" to PropertyType.STRING, "secret" to PropertyType.STRING))
        )
        store = ObjectStore(o, clock)
        policy = AccessPolicy(o)
        store.upsert("Doc", mapOf("docId" to "d1", "owner" to "alice", "secret" to "s"))
    }

    @Test(expected = OntologyValidationException::class)
    fun unknownTypeRejected() {
        policy.register(TypePolicy("Nope", setOf("r"), setOf("r")))
    }

    @Test(expected = OntologyValidationException::class)
    fun rowRuleOnUnknownPropertyRejected() {
        policy.register(TypePolicy("Doc", setOf("r"), setOf("r"), rowRule = RowRule("ghost", "uid")))
    }

    @Test(expected = OntologyValidationException::class)
    fun blankPrincipalAttributeRejected() {
        policy.register(TypePolicy("Doc", setOf("r"), setOf("r"), rowRule = RowRule("owner", " ")))
    }

    @Test(expected = OntologyValidationException::class)
    fun columnRuleOnUnknownPropertyRejected() {
        policy.register(TypePolicy("Doc", setOf("r"), setOf("r"), columnRoles = mapOf("ghost" to setOf("x"))))
    }

    @Test(expected = OntologyValidationException::class)
    fun primaryKeyCannotBeColumnRestricted() {
        policy.register(TypePolicy("Doc", setOf("r"), setOf("r"), columnRoles = mapOf("docId" to setOf("x"))))
    }

    @Test
    fun rejectedRegistrationLeavesNoPolicyAndDefaultDenies() {
        runCatching { policy.register(TypePolicy("Doc", setOf("r"), setOf("r"), columnRoles = mapOf("docId" to setOf("x")))) }
        assertNull(policy.policyFor("Doc"))
        val d = policy.checkTypeRead(Principal("u", setOf("r")), "Doc")
        assertFalse(d.allowed)
        assertTrue(d.reason!!.contains("default deny"))
    }

    @Test
    fun bypassRoleSkipsRowRuleAndMaskHidesRestrictedColumns() {
        policy.register(
            TypePolicy(
                "Doc", setOf("reader", "admin"), setOf("admin"),
                rowRule = RowRule("owner", "uid"), rowBypassRoles = setOf("admin"),
                columnRoles = mapOf("secret" to setOf("admin")),
            )
        )
        val doc = store.get("Doc", "d1")!!
        val alice = Principal("alice", setOf("reader"), mapOf("uid" to "alice"))
        val bob = Principal("bob", setOf("reader"), mapOf("uid" to "bob"))
        val noAttr = Principal("eve", setOf("reader"))
        val admin = Principal("root", setOf("admin"))

        val seen = policy.mask(alice, doc)
        assertNotNull(seen)
        assertFalse("secret" in seen!!.properties)
        assertEquals("alice", seen.properties["owner"])
        assertNull(policy.mask(bob, doc))
        assertNull(policy.mask(noAttr, doc))
        assertTrue(policy.mask(admin, doc)!!.properties.containsKey("secret"))
    }

    @Test
    fun reRegisterReplacesPolicy() {
        policy.register(TypePolicy("Doc", setOf("a"), setOf("a")))
        policy.register(TypePolicy("Doc", setOf("b"), setOf("b")))
        assertFalse(policy.checkTypeRead(Principal("u", setOf("a")), "Doc").allowed)
        assertTrue(policy.checkTypeRead(Principal("u", setOf("b")), "Doc").allowed)
    }
}
