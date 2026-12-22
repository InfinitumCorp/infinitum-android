package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistryIsolationTest {

    @Test
    fun mutatingSuppliedCollectionsAfterRegistrationDoesNotChangeTheType() {
        val props = linkedMapOf("id" to PropertyType.STRING)
        val tags = linkedMapOf("domain" to "x")
        val req = linkedSetOf<String>()
        val o = Ontology()
        o.registerObjectType(ObjectType("Thing", 1, properties = props, primaryKey = "id", required = req, tags = tags))
        props["extra"] = PropertyType.INTEGER
        tags["late"] = "y"
        req.add("extra")
        val t = o.getObjectType("Thing")!!
        assertEquals(setOf("id"), t.properties.keys)
        assertEquals(setOf("domain"), t.tags.keys)
        assertTrue(t.required.isEmpty())
    }

    @Test
    fun registeredCollectionsAreReadOnly() {
        val o = Ontology()
        o.registerObjectType(ObjectType("Thing", 1, properties = mapOf("id" to PropertyType.STRING), primaryKey = "id"))
        val t = o.getObjectType("Thing")!!
        @Suppress("UNCHECKED_CAST")
        assertThrows(UnsupportedOperationException::class.java) {
            (t.properties as MutableMap<String, PropertyType>)["x"] = PropertyType.STRING
        }
    }

    @Test
    fun versionHistoryIsOldestFirstAndUnknownTypesAreEmptyOrRefused() {
        val o = Ontology()
        val base = mapOf("id" to PropertyType.STRING)
        o.registerObjectType(ObjectType("Thing", 1, properties = base, primaryKey = "id"))
        o.registerObjectType(ObjectType("Thing", 3, properties = base + ("n" to PropertyType.INTEGER), primaryKey = "id"))
        assertEquals(listOf(1, 3), o.versionHistory("Thing").map { it.version })
        assertEquals(3, o.getObjectType("Thing")!!.version)
        assertTrue(o.versionHistory("Nope").isEmpty())
        assertNull(o.getObjectType("Nope"))
        assertThrows(OntologyValidationException::class.java) { o.deprecateObjectType("Nope", "n") }
    }

    @Test
    fun rejectedRegistrationLeavesRegistryUnchanged() {
        val o = Ontology()
        val base = mapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER)
        o.registerObjectType(ObjectType("Thing", 1, properties = base, primaryKey = "id"))
        assertThrows(OntologyValidationException::class.java) {
            o.registerObjectType(ObjectType("Thing", 2, properties = mapOf("id" to PropertyType.STRING), primaryKey = "id"))
        }
        assertEquals(1, o.getObjectType("Thing")!!.version)
        assertEquals(1, o.versionHistory("Thing").size)
    }
}
