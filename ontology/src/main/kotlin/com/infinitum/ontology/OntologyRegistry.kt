package com.infinitum.ontology

import java.time.Instant

/**
 * Registry for typed Object definitions in the Infinitum Ontology.
 */
data class ObjectType(
    val id: String,
    val version: Int,
    val createdAt: Instant = Instant.now(),
    val properties: Map<String, PropertyType>
)

enum class PropertyType {
    STRING,
    INTEGER,
    BOOLEAN,
    DOUBLE
}

object OntologyRegistry {
    private val objectTypes = mutableMapOf<String, ObjectType>()

    fun registerObjectType(type: ObjectType) {
        if (objectTypes.containsKey(type.id)) {
            val existing = objectTypes[type.id]!!
            if (type.version <= existing.version) {
                throw IllegalArgumentException("New version must be higher than ${existing.version}")
            }
        }
        objectTypes[type.id] = type
    }

    fun getObjectType(id: String): ObjectType? = objectTypes[id]
}
