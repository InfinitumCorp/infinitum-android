package com.infinitum.ontology

/**
 * Defines a relationship between two ObjectTypes.
 *
 * Direction is source -> target. [cardinality] is read the same way: ONE_TO_MANY means
 * one source has many targets and each target has at most one source.
 * A bidirectional link is also traversed target -> source as an outgoing edge.
 */
data class LinkType(
    val id: String,
    val sourceTypeId: String,
    val targetTypeId: String,
    val cardinality: Cardinality,
    val isBidirectional: Boolean = false,
    val description: String = "",
)

enum class Cardinality {
    /** Each source has at most one target and each target at most one source. */
    ONE_TO_ONE,
    /** Each target has at most one source. */
    ONE_TO_MANY,
    /** Each source has at most one target. */
    MANY_TO_ONE,
    /** No limits. */
    MANY_TO_MANY;

    val singleTargetPerSource: Boolean get() = this == ONE_TO_ONE || this == MANY_TO_ONE
    val singleSourcePerTarget: Boolean get() = this == ONE_TO_ONE || this == ONE_TO_MANY
}
