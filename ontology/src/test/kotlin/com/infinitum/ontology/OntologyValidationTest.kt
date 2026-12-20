package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OntologyValidationTest {

    private fun device(version: Int = 1, extra: Map<String, PropertyType> = emptyMap()) = ObjectType(
        id = "Device",
        version = version,
        properties = linkedMapOf("deviceId" to PropertyType.STRING, "name" to PropertyType.STRING) + extra,
        primaryKey = "deviceId",
        tags = mapOf("domain" to "hardware"),
    )

    @Test
    fun rejectsBadNamesEmptyTypesAndBadPrimaryKeys() {
        val o = Ontology()
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("1bad", 1, properties = mapOf("id" to PropertyType.STRING)))
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("Empty", 1, properties = emptyMap()))
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("T", 1, properties = mapOf("a-b" to PropertyType.STRING)))
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("T", 1, properties = mapOf("id" to PropertyType.STRING), primaryKey = "nope"))
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("T", 1, properties = mapOf("at" to PropertyType.TIMESTAMP)))
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(
                ObjectType("T", 1, properties = mapOf("id" to PropertyType.STRING), required = setOf("ghost"))
            )
        }
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("T", 0, properties = mapOf("id" to PropertyType.STRING)))
        }
        assertTrue(o.objectTypes().isEmpty())
    }

    @Test
    fun versionsMustIncreaseAndOnlyAddProperties() {
        val o = Ontology()
        o.registerObjectType(device())
        assertThrows(OntologyValidationException::class.java) { o.registerObjectType(device(1)) }
        // Removing a property breaks existing data.
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("Device", 2, properties = mapOf("deviceId" to PropertyType.STRING), primaryKey = "deviceId"))
        }
        // Retyping a property breaks existing data.
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(
                ObjectType("Device", 2, properties = mapOf("deviceId" to PropertyType.STRING, "name" to PropertyType.INTEGER), primaryKey = "deviceId")
            )
        }
        // Making an existing optional property required breaks existing data.
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(device(2).copy(required = setOf("name")))
        }
        // Changing the primary key is refused.
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(device(2).copy(primaryKey = "name"))
        }
        o.registerObjectType(device(2, mapOf("model" to PropertyType.STRING)))
        assertEquals(listOf(1, 2), o.versionHistory("Device").map { it.version })
        assertEquals("hardware", o.getObjectType("Device")!!.tags["domain"])
    }

    @Test
    fun deprecationRecordsANewVersion() {
        val o = Ontology()
        o.registerObjectType(device())
        val d = o.deprecateObjectType("Device", "replaced by Node")
        assertEquals(2, d.version)
        assertTrue(o.getObjectType("Device")!!.deprecated)
        assertEquals("replaced by Node", o.getObjectType("Device")!!.deprecationNote)
        // Idempotent.
        assertEquals(2, o.deprecateObjectType("Device", "again").version)
        assertEquals(2, o.versionHistory("Device").size)
    }

    @Test
    fun linkTypesNeedRegisteredLiveEndsAndUniqueIds() {
        val o = Ontology()
        o.registerObjectType(device())
        o.registerObjectType(ObjectType("User", 1, properties = mapOf("userId" to PropertyType.STRING)))
        assertThrows(OntologyValidationException::class.java) {
            o.registerLinkType(LinkType("owns", "User", "Ghost", Cardinality.ONE_TO_MANY))
        }
        assertNull(o.getLinkType("owns"))
        val owns = LinkType("owns", "User", "Device", Cardinality.ONE_TO_MANY)
        o.registerLinkType(owns)
        assertEquals(owns, o.getLinkType("owns"))
        assertThrows(OntologyValidationException::class.java) { o.registerLinkType(owns) }
        o.deprecateObjectType("User", "gone")
        assertThrows(OntologyValidationException::class.java) {
            o.registerLinkType(LinkType("uses", "User", "Device", Cardinality.MANY_TO_MANY))
        }
    }

    @Test
    fun propertyTypesAcceptOnlyMatchingValues() {
        assertTrue(PropertyType.INTEGER.accepts(3) && PropertyType.INTEGER.accepts(3L))
        assertTrue(!PropertyType.INTEGER.accepts(3.0) && !PropertyType.INTEGER.accepts("3"))
        assertTrue(PropertyType.DOUBLE.accepts(1.5) && PropertyType.DOUBLE.accepts(2))
        assertTrue(!PropertyType.DOUBLE.accepts(Double.NaN) && !PropertyType.DOUBLE.accepts(Double.POSITIVE_INFINITY))
        assertTrue(PropertyType.BOOLEAN.accepts(true) && !PropertyType.BOOLEAN.accepts("true"))
        assertTrue(PropertyType.TIMESTAMP.accepts(0L) && PropertyType.TIMESTAMP.accepts(java.time.Instant.EPOCH))
        assertTrue(!PropertyType.STRING.accepts(1))
    }
}
