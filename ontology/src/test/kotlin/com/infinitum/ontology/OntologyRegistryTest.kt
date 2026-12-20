package com.infinitum.ontology

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*
import java.time.Instant

class OntologyRegistryTest {

    @Test
    fun testRegisterObjectType() {
        val type = ObjectType(
            id = "User",
            version = 1,
            properties = mapOf("name" to PropertyType.STRING)
        )
        OntologyRegistry.registerObjectType(type)
        assertEquals(type, OntologyRegistry.getObjectType("User"))
    }

    @Test
    fun testVersionUpgrade() {
        val typeV1 = ObjectType("Device", 1, Instant.now(), mapOf("id" to PropertyType.STRING))
        OntologyRegistry.registerObjectType(typeV1)
        
        val typeV2 = ObjectType("Device", 2, Instant.now(), mapOf("id" to PropertyType.STRING, "model" to PropertyType.STRING))
        OntologyRegistry.registerObjectType(typeV2)
        
        assertEquals(2, OntologyRegistry.getObjectType("Device")?.version)
    }
}
