package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ObjectStoreTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-20T00:00:00Z"), ZoneOffset.UTC)
    private lateinit var o: Ontology
    private lateinit var s: ObjectStore

    @Before
    fun setUp() {
        o = Ontology()
        o.registerObjectType(
            ObjectType(
                "User", 1,
                properties = linkedMapOf("userId" to PropertyType.STRING, "age" to PropertyType.INTEGER),
            )
        )
        o.registerObjectType(
            ObjectType(
                "Device", 1,
                properties = linkedMapOf(
                    "deviceId" to PropertyType.STRING,
                    "active" to PropertyType.BOOLEAN,
                    "battery" to PropertyType.DOUBLE,
                ),
                required = setOf("active"),
            )
        )
        o.registerLinkType(LinkType("owns", "User", "Device", Cardinality.ONE_TO_MANY))
        o.registerLinkType(LinkType("primary", "User", "Device", Cardinality.ONE_TO_ONE))
        o.registerLinkType(LinkType("shares", "User", "Device", Cardinality.MANY_TO_MANY))
        o.registerLinkType(LinkType("friend", "User", "User", Cardinality.MANY_TO_MANY, isBidirectional = true))
        s = ObjectStore(o, clock)
        s.upsert("User", mapOf("userId" to "u1", "age" to 30))
        s.upsert("User", mapOf("userId" to "u2"))
        s.upsert("Device", mapOf("deviceId" to "d1", "active" to true, "battery" to 0.5))
        s.upsert("Device", mapOf("deviceId" to "d2", "active" to false))
    }

    @Test
    fun writesAreValidatedAgainstTheType() {
        assertThrows(OntologyValidationException::class.java) { s.upsert("Ghost", mapOf("x" to 1)) }
        assertThrows(OntologyValidationException::class.java) {
            s.upsert("User", mapOf("userId" to "u3", "nickname" to "x"))
        }
        assertThrows(OntologyValidationException::class.java) { s.upsert("User", mapOf("age" to 3)) }
        assertThrows(OntologyValidationException::class.java) { s.upsert("Device", mapOf("deviceId" to "d3")) }
        assertThrows(OntologyValidationException::class.java) {
            s.upsert("User", mapOf("userId" to "u3", "age" to "thirty"))
        }
        assertNull(s.get("User", "u3"))
        val u = s.get("User", "u1")!!
        assertEquals(30, u.properties["age"])
        assertEquals(1, u.typeVersion)
        assertEquals(clock.instant(), u.updatedAt)
    }

    @Test
    fun upsertReplacesByPrimaryKeyAndDeprecatedTypesRefuseWrites() {
        s.upsert("User", mapOf("userId" to "u1", "age" to 31))
        assertEquals(2, s.all("User").size)
        assertEquals(31, s.get("User", "u1")!!.properties["age"])
        o.deprecateObjectType("User", "use Account")
        val e = assertThrows(OntologyValidationException::class.java) { s.upsert("User", mapOf("userId" to "u9")) }
        assertTrue(e.message!!.contains("use Account"))
        // Reads still work.
        assertEquals(31, s.get("User", "u1")!!.properties["age"])
    }

    @Test
    fun linksNeedExistingObjectsAndRespectCardinality() {
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u1", "nope") }
        assertThrows(OntologyValidationException::class.java) { s.link("nolink", "u1", "d1") }

        // ONE_TO_MANY: a user owns many devices, a device has one owner.
        s.link("owns", "u1", "d1")
        s.link("owns", "u1", "d2")
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u2", "d1") }
        assertThrows(OntologyValidationException::class.java) { s.link("owns", "u1", "d1") }

        // ONE_TO_ONE: one each way.
        s.link("primary", "u1", "d1")
        assertThrows(OntologyValidationException::class.java) { s.link("primary", "u1", "d2") }
        assertThrows(OntologyValidationException::class.java) { s.link("primary", "u2", "d1") }

        // MANY_TO_MANY: anything but duplicates.
        s.link("shares", "u1", "d1"); s.link("shares", "u2", "d1"); s.link("shares", "u2", "d2")
        assertEquals(3, s.links().count { it.linkTypeId == "shares" })

        // After unlinking, the slot is free again.
        assertTrue(s.unlink("owns", "u1", "d1"))
        assertFalse(s.unlink("owns", "u1", "d1"))
        s.link("owns", "u2", "d1")
    }

    @Test
    fun manyToOneLimitsTargetsPerSource() {
        o.registerLinkType(LinkType("assignedTo", "Device", "User", Cardinality.MANY_TO_ONE))
        s.link("assignedTo", "d1", "u1")
        s.link("assignedTo", "d2", "u1")
        assertThrows(OntologyValidationException::class.java) { s.link("assignedTo", "d1", "u2") }
    }

    @Test
    fun neighboursFollowDirectionAndBidirectionalLinks() {
        s.link("owns", "u1", "d1")
        s.link("owns", "u1", "d2")
        s.link("shares", "u2", "d1")
        s.link("friend", "u1", "u2")

        val out = s.neighbours("User", "u1", Direction.OUTGOING)
        assertEquals(listOf("d1", "d2", "u2"), out.map { it.obj.key })
        assertEquals(listOf("d1", "d2"), s.neighbours("User", "u1", linkTypeId = "owns").map { it.obj.key })

        val intoD1 = s.neighbours("Device", "d1", Direction.INCOMING)
        assertEquals(listOf("u1" to "owns", "u2" to "shares"), intoD1.map { it.obj.key to it.linkTypeId })
        assertTrue(s.neighbours("Device", "d1", Direction.OUTGOING).isEmpty())

        // Bidirectional: u2 sees u1 as an outgoing friend.
        val f = s.neighbours("User", "u2", Direction.OUTGOING, "friend").single()
        assertEquals("u1", f.obj.key)
        assertTrue(f.outgoing)

        // Self-link is reported once.
        s.link("friend", "u1", "u1")
        assertEquals(listOf("u2", "u1"), s.neighbours("User", "u1", linkTypeId = "friend").map { it.obj.key })
    }

    @Test
    fun sameTypeDirectedLinkRespectsDirection() {
        o.registerLinkType(LinkType("manages", "User", "User", Cardinality.ONE_TO_MANY))
        s.link("manages", "u1", "u2")

        val fromBoss = s.neighbours("User", "u1", Direction.OUTGOING, "manages").single()
        assertEquals("u2", fromBoss.obj.key)
        assertTrue(fromBoss.outgoing)
        assertTrue(s.neighbours("User", "u1", Direction.INCOMING, "manages").isEmpty())

        val fromReport = s.neighbours("User", "u2", Direction.INCOMING, "manages").single()
        assertEquals("u1", fromReport.obj.key)
        assertFalse(fromReport.outgoing)
        assertTrue(s.neighbours("User", "u2", Direction.OUTGOING, "manages").isEmpty())

        assertTrue(s.delete("User", "u2"))
        assertTrue(s.links().isEmpty())
    }

    @Test
    fun deleteRemovesTouchingLinks() {
        s.link("owns", "u1", "d1")
        s.link("shares", "u2", "d1")
        s.link("owns", "u1", "d2")
        assertTrue(s.delete("Device", "d1"))
        assertFalse(s.delete("Device", "d1"))
        assertEquals(listOf("owns" to "d2"), s.links().map { it.linkTypeId to it.targetKey })
        assertEquals(listOf("d2"), s.neighbours("User", "u1").map { it.obj.key })
    }

    @Test
    fun returnedObjectsCannotMutateStoredState() {
        val src = linkedMapOf<String, Any?>("userId" to "m1", "age" to 5L)
        val stored = s.upsert("User", src)
        src["age"] = 99L
        @Suppress("UNCHECKED_CAST")
        val props = s.get("User", "m1")!!.properties as MutableMap<String, Any?>
        assertThrows(UnsupportedOperationException::class.java) { props["age"] = 1L }
        assertEquals(5L, stored.properties["age"])
        assertEquals(5L, s.get("User", "m1")!!.properties["age"])
    }

    @Test
    fun nonFiniteDoublesAreRejected() {
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertThrows(OntologyValidationException::class.java) {
                s.upsert("Device", mapOf("deviceId" to "d", "active" to true, "battery" to bad))
            }
        }
        s.upsert("Device", mapOf("deviceId" to "ok", "active" to true, "battery" to 0.5f))
    }
}
