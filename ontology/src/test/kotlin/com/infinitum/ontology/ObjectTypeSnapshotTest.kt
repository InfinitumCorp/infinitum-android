package com.infinitum.ontology

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ObjectTypeSnapshotTest {
    @Test
    fun mutatingSuppliedCollectionsAfterRegistrationDoesNotAffectRegisteredType() {
        val ont = Ontology()
        val props = linkedMapOf("id" to PropertyType.STRING, "n" to PropertyType.INTEGER)
        val required = mutableSetOf("n")
        val tags = mutableMapOf("k" to "v")
        ont.registerObjectType(ObjectType("Thing", 1, properties = props, primaryKey = "id", required = required, tags = tags))

        props.remove("n")
        props["id"] = PropertyType.BOOLEAN
        required.clear()
        tags["x"] = "y"

        val t = ont.getObjectType("Thing")!!
        assertEquals(PropertyType.INTEGER, t.properties["n"])
        assertEquals(PropertyType.STRING, t.properties["id"])
        assertEquals(setOf("n"), t.required)
        assertEquals(mapOf("k" to "v"), t.tags)
        assertFalse(ont.versionHistory("Thing").single().properties.isEmpty())
    }
}
