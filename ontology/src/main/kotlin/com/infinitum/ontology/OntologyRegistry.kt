package com.infinitum.ontology

import java.time.Instant

/** Thrown when a type definition or a write breaks the ontology's rules. */
class OntologyValidationException(message: String) : IllegalArgumentException(message)

/** Value types an ontology property may hold. */
enum class PropertyType {
    STRING,
    /** 64-bit whole number; accepts Int or Long values. */
    INTEGER,
    BOOLEAN,
    /** Any finite number. */
    DOUBLE,
    /** Epoch milliseconds (Long) or an [Instant]. */
    TIMESTAMP;

    /** True if [value] (non-null) is acceptable for this type. */
    fun accepts(value: Any): Boolean = when (this) {
        STRING -> value is String
        INTEGER -> value is Int || value is Long
        BOOLEAN -> value is Boolean
        DOUBLE -> (value is Double && value.isFinite()) || (value is Float && value.isFinite()) ||
            value is Int || value is Long
        TIMESTAMP -> value is Long || value is Instant
    }
}

/**
 * A typed object definition (the ontology's equivalent of a governed table).
 *
 * [primaryKey] must name a STRING or INTEGER property; it is always required.
 * New versions of a type may only add properties (no removal, no retyping), so data
 * written under an older version stays valid.
 */
data class ObjectType(
    val id: String,
    val version: Int,
    val createdAt: Instant = Instant.now(),
    val properties: Map<String, PropertyType>,
    val primaryKey: String = properties.keys.firstOrNull() ?: "",
    val required: Set<String> = emptySet(),
    val description: String = "",
    val tags: Map<String, String> = emptyMap(),
    val deprecated: Boolean = false,
    val deprecationNote: String? = null,
) {
    /** Properties that must be present and non-null on every write. */
    val requiredProperties: Set<String> get() = required + primaryKey
}

internal object Names {
    private val ID = Regex("^[A-Za-z][A-Za-z0-9_]{0,63}$")
    fun check(kind: String, name: String) {
        if (!ID.matches(name)) {
            throw OntologyValidationException(
                "$kind name '$name' must start with a letter and use only letters, digits and _ (max 64)"
            )
        }
    }
}

/**
 * Registry of object and link types. Each instance is an independent ontology;
 * [OntologyRegistry] is the process-wide default. All methods are thread-safe.
 */
open class Ontology {
    private val objectTypes = LinkedHashMap<String, ObjectType>()
    private val history = LinkedHashMap<String, MutableList<ObjectType>>()
    private val linkTypes = LinkedHashMap<String, LinkType>()

    /** Registers a new type, or a higher version of an existing one. */
    @Synchronized
    fun registerObjectType(supplied: ObjectType) {
        // Snapshot the collections so later mutation by the caller cannot alter a registered type.
        val type = supplied.copy(
            properties = java.util.Collections.unmodifiableMap(LinkedHashMap(supplied.properties)),
            required = java.util.Collections.unmodifiableSet(LinkedHashSet(supplied.required)),
            tags = java.util.Collections.unmodifiableMap(LinkedHashMap(supplied.tags)),
        )
        validateShape(type)
        val existing = objectTypes[type.id]
        if (existing != null) {
            if (type.version <= existing.version) {
                throw OntologyValidationException("New version must be higher than ${existing.version}")
            }
            if (type.primaryKey != existing.primaryKey) {
                throw OntologyValidationException(
                    "Type '${type.id}' cannot change its primary key ('${existing.primaryKey}' -> '${type.primaryKey}')"
                )
            }
            for ((name, kind) in existing.properties) {
                val now = type.properties[name]
                    ?: throw OntologyValidationException("Type '${type.id}' v${type.version} removes property '$name'")
                if (now != kind) {
                    throw OntologyValidationException(
                        "Type '${type.id}' v${type.version} changes '$name' from $kind to $now"
                    )
                }
            }
            val newlyRequired = type.requiredProperties - existing.requiredProperties
            if (newlyRequired.isNotEmpty()) {
                throw OntologyValidationException(
                    "Type '${type.id}' v${type.version} makes existing data invalid: newly required $newlyRequired"
                )
            }
        }
        objectTypes[type.id] = type
        history.getOrPut(type.id) { mutableListOf() }.add(type)
    }

    @Synchronized
    fun getObjectType(id: String): ObjectType? = objectTypes[id]

    @Synchronized
    fun objectTypes(): List<ObjectType> = objectTypes.values.toList()

    /** Every registered version of [id], oldest first. */
    @Synchronized
    fun versionHistory(id: String): List<ObjectType> = history[id]?.toList() ?: emptyList()

    /** Marks a type deprecated by recording a new version; writes to it are then refused. */
    @Synchronized
    fun deprecateObjectType(id: String, note: String): ObjectType {
        val current = objectTypes[id] ?: throw OntologyValidationException("Unknown object type '$id'")
        if (current.deprecated) return current
        val next = current.copy(
            version = current.version + 1,
            createdAt = Instant.now(),
            deprecated = true,
            deprecationNote = note,
        )
        registerObjectType(next)
        return next
    }

    /** Registers a link type; both end types must already exist. Link ids are unique. */
    @Synchronized
    fun registerLinkType(link: LinkType) = addLinkType(link, restoring = false)

    /**
     * Snapshot restore: an end type may have been deprecated after the link was registered,
     * so only existence is checked. Everything else is validated as in [registerLinkType].
     */
    @Synchronized
    internal fun restoreLinkType(link: LinkType) = addLinkType(link, restoring = true)

    private fun addLinkType(link: LinkType, restoring: Boolean) {
        Names.check("Link type", link.id)
        if (linkTypes.containsKey(link.id)) {
            throw OntologyValidationException("Link type '${link.id}' is already registered")
        }
        for (end in listOf(link.sourceTypeId, link.targetTypeId)) {
            val t = objectTypes[end] ?: throw OntologyValidationException(
                "Link type '${link.id}' refers to unknown object type '$end'"
            )
            if (t.deprecated && !restoring) {
                throw OntologyValidationException("Link type '${link.id}' refers to deprecated type '$end'")
            }
        }
        linkTypes[link.id] = link
    }

    @Synchronized
    fun getLinkType(id: String): LinkType? = linkTypes[id]

    @Synchronized
    fun linkTypes(): List<LinkType> = linkTypes.values.toList()

    private fun validateShape(type: ObjectType) {
        Names.check("Object type", type.id)
        if (type.version < 1) throw OntologyValidationException("Version of '${type.id}' must be >= 1")
        if (type.properties.isEmpty()) {
            throw OntologyValidationException("Object type '${type.id}' needs at least one property")
        }
        type.properties.keys.forEach { Names.check("Property", it) }
        val pkType = type.properties[type.primaryKey] ?: throw OntologyValidationException(
            "Primary key '${type.primaryKey}' of '${type.id}' is not one of its properties"
        )
        if (pkType != PropertyType.STRING && pkType != PropertyType.INTEGER) {
            throw OntologyValidationException("Primary key of '${type.id}' must be STRING or INTEGER, not $pkType")
        }
        val unknown = type.required - type.properties.keys
        if (unknown.isNotEmpty()) {
            throw OntologyValidationException("Required properties $unknown are not defined on '${type.id}'")
        }
        type.tags.keys.forEach { Names.check("Tag", it) }
    }
}

/** Process-wide default ontology. Prefer a dedicated [Ontology] instance in services and tests. */
object OntologyRegistry : Ontology()
