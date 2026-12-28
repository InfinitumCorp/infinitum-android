package com.infinitum.ontology.action

import com.infinitum.ontology.Filter
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class ReadHiddenColumnNestedFilterTest {
    private lateinit var ex: ActionExecutor
    private val owner = Principal("alice", setOf("owner"), mapOf("userId" to "u1"))
    private val admin = Principal("root", setOf("admin"))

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
        val store = ObjectStore(o)
        store.upsert("Vault", mapOf("vaultId" to "v1", "ownerId" to "u1", "keyRef" to "secret-1"))
        val policy = AccessPolicy(o)
        policy.register(
            TypePolicy(
                "Vault", setOf("owner", "admin"), setOf("owner", "admin"),
                RowRule("ownerId", "userId"), setOf("admin"), mapOf("keyRef" to setOf("admin")),
            )
        )
        ex = ActionExecutor(store, ActionRegistry(o), policy)
    }

    private val probe = Filter.Eq("keyRef", "secret-1")

    @Test
    fun nestedHiddenFilterIsRefusedInAndOrNot() {
        listOf(
            Filter.And(listOf(Filter.Eq("vaultId", "v1"), probe)),
            Filter.Or(listOf(Filter.Eq("vaultId", "v1"), probe)),
            Filter.Not(probe),
            Filter.Not(Filter.And(listOf(Filter.Or(listOf(probe))))),
        ).forEach { f -> assertThrows(SecurityException::class.java) { ex.read(owner, "Vault", f) } }
    }

    @Test
    fun visibleColumnFilterWorksAndHiddenColumnIsMasked() {
        val rows = ex.read(owner, "Vault", Filter.And(listOf(Filter.Eq("vaultId", "v1"), Filter.Not(Filter.IsNull("ownerId")))))
        assertEquals(1, rows.size)
        assertFalse(rows[0].properties.containsKey("keyRef") && rows[0].properties["keyRef"] != null)
    }

    @Test
    fun privilegedRoleMayFilterOnHiddenColumn() {
        assertEquals(1, ex.read(admin, "Vault", Filter.And(listOf(probe))).size)
    }
}
