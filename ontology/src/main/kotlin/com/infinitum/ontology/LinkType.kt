package com.infinitum.ontology

/**
 * Defines a relationship between two ObjectTypes.
 */
data class LinkType(
    val id: String,
    val sourceTypeId: String,
    val targetTypeId: String,
    val cardinality: Cardinality,
    val isBidirectional: Boolean = false
)

enum class Cardinality {
    ONE_TO_ONE,
    ONE_TO_MANY,
    MANY_TO_MANY
}
