package com.infinitum.ontology

import java.time.Clock
import java.time.Instant

/** One stored object. [key] is the primary key value rendered as a string. */
data class OntologyObject(
    val typeId: String,
    val key: String,
    val typeVersion: Int,
    val properties: Map<String, Any?>,
    val updatedAt: Instant,
)

/** A stored link instance between two objects. */
data class LinkInstance(
    val linkTypeId: String,
    val sourceKey: String,
    val targetKey: String,
    val createdAt: Instant,
)

enum class Direction { OUTGOING, INCOMING, BOTH }

/** A neighbour reached over one link. */
data class Neighbour(val obj: OntologyObject, val linkTypeId: String, val outgoing: Boolean)

/**
 * In-memory instance store for an [Ontology]. Every write is checked against the
 * current object type (unknown properties, missing required values, wrong value types,
 * deprecated types) and every link against its link type (end types exist, both objects
 * exist, cardinality). Thread-safe.
 */
class ObjectStore(
    val ontology: Ontology,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val objects = LinkedHashMap<String, LinkedHashMap<String, OntologyObject>>()
    private val links = LinkedHashSet<LinkInstance>()

    /** Inserts or replaces the object whose primary key is in [properties]. */
    @Synchronized
    fun upsert(typeId: String, properties: Map<String, Any?>): OntologyObject {
        val type = checkWrite(typeId, properties)
        val key = properties.getValue(type.primaryKey).toString()
        val obj = OntologyObject(typeId, key, type.version, frozen(properties), clock.instant())
        objects.getOrPut(typeId) { LinkedHashMap() }[key] = obj
        return obj
    }

    /**
     * Runs every check [upsert] would run, without writing. Returns the current type.
     * Used by governed actions for dry runs.
     */
    @Synchronized
    fun checkWrite(typeId: String, properties: Map<String, Any?>): ObjectType {
        val type = ontology.getObjectType(typeId)
            ?: throw OntologyValidationException("Unknown object type '$typeId'")
        if (type.deprecated) {
            throw OntologyValidationException(
                "Object type '$typeId' is deprecated" + (type.deprecationNote?.let { ": $it" } ?: "")
            )
        }
        validateValues(type, properties)
        return type
    }

    /**
     * Snapshot restore: validates [obj] against its type like [upsert], but keeps its key,
     * type version and timestamp, and also accepts objects of types deprecated since.
     */
    @Synchronized
    internal fun restore(obj: OntologyObject) {
        val type = ontology.getObjectType(obj.typeId)
            ?: throw OntologyValidationException("Unknown object type '${obj.typeId}'")
        validateValues(type, obj.properties)
        val key = obj.properties.getValue(type.primaryKey).toString()
        if (key != obj.key) {
            throw OntologyValidationException("Key '${obj.key}' of '${obj.typeId}' does not match its primary key '$key'")
        }
        if (obj.typeVersion < 1 || obj.typeVersion > type.version) {
            throw OntologyValidationException("'${obj.typeId}' '${obj.key}' has unknown type version ${obj.typeVersion}")
        }
        val byKey = objects.getOrPut(obj.typeId) { LinkedHashMap() }
        if (byKey.containsKey(key)) throw OntologyValidationException("Duplicate ${obj.typeId} '$key'")
        byKey[key] = obj.copy(properties = frozen(obj.properties))
    }

    /** Snapshot restore: checks the link like [link] but keeps its creation time. */
    @Synchronized
    internal fun restoreLink(inst: LinkInstance) {
        addLink(inst.linkTypeId, inst.sourceKey, inst.targetKey, inst.createdAt)
    }

    @Synchronized
    fun get(typeId: String, key: String): OntologyObject? = objects[typeId]?.get(key)

    /** All objects of [typeId], in insertion order. */
    @Synchronized
    fun all(typeId: String): List<OntologyObject> = objects[typeId]?.values?.toList() ?: emptyList()

    /** Deletes the object and every link touching it. Returns false if it did not exist. */
    @Synchronized
    fun delete(typeId: String, key: String): Boolean {
        objects[typeId]?.remove(key) ?: return false
        links.removeIf { l ->
            val lt = ontology.getLinkType(l.linkTypeId) ?: return@removeIf false
            (lt.sourceTypeId == typeId && l.sourceKey == key) || (lt.targetTypeId == typeId && l.targetKey == key)
        }
        return true
    }

    /** Creates a link; both objects must exist and the link type's cardinality must hold. */
    @Synchronized
    fun link(linkTypeId: String, sourceKey: String, targetKey: String): LinkInstance =
        addLink(linkTypeId, sourceKey, targetKey, clock.instant())

    private fun addLink(linkTypeId: String, sourceKey: String, targetKey: String, createdAt: Instant): LinkInstance {
        checkLink(linkTypeId, sourceKey, targetKey)
        val inst = LinkInstance(linkTypeId, sourceKey, targetKey, createdAt)
        links.add(inst)
        return inst
    }

    /** Runs every check [link] would run, without writing. Used by governed actions for dry runs. */
    @Synchronized
    fun checkLink(linkTypeId: String, sourceKey: String, targetKey: String): LinkType {
        val lt = ontology.getLinkType(linkTypeId)
            ?: throw OntologyValidationException("Unknown link type '$linkTypeId'")
        if (get(lt.sourceTypeId, sourceKey) == null) {
            throw OntologyValidationException("No ${lt.sourceTypeId} '$sourceKey' for link '$linkTypeId'")
        }
        if (get(lt.targetTypeId, targetKey) == null) {
            throw OntologyValidationException("No ${lt.targetTypeId} '$targetKey' for link '$linkTypeId'")
        }
        val ofType = links.filter { it.linkTypeId == linkTypeId }
        if (ofType.any { it.sourceKey == sourceKey && it.targetKey == targetKey }) {
            throw OntologyValidationException("Link '$linkTypeId' $sourceKey -> $targetKey already exists")
        }
        if (lt.cardinality.singleTargetPerSource && ofType.any { it.sourceKey == sourceKey }) {
            throw OntologyValidationException(
                "Cardinality ${lt.cardinality} of '$linkTypeId': ${lt.sourceTypeId} '$sourceKey' already has a target"
            )
        }
        if (lt.cardinality.singleSourcePerTarget && ofType.any { it.targetKey == targetKey }) {
            throw OntologyValidationException(
                "Cardinality ${lt.cardinality} of '$linkTypeId': ${lt.targetTypeId} '$targetKey' already has a source"
            )
        }
        return lt
    }

    /** True if that exact link exists. */
    @Synchronized
    fun hasLink(linkTypeId: String, sourceKey: String, targetKey: String): Boolean =
        links.any { it.linkTypeId == linkTypeId && it.sourceKey == sourceKey && it.targetKey == targetKey }

    @Synchronized
    fun unlink(linkTypeId: String, sourceKey: String, targetKey: String): Boolean =
        links.removeIf { it.linkTypeId == linkTypeId && it.sourceKey == sourceKey && it.targetKey == targetKey }

    @Synchronized
    fun links(): List<LinkInstance> = links.toList()

    /**
     * Objects one hop from ([typeId], [key]). Bidirectional links are returned for every
     * [direction] and reported as outgoing from both ends; a self-link appears once.
     * [linkTypeId] restricts the hop to one link type.
     */
    @Synchronized
    fun neighbours(
        typeId: String,
        key: String,
        direction: Direction = Direction.BOTH,
        linkTypeId: String? = null,
    ): List<Neighbour> {
        val out = ArrayList<Neighbour>()
        for (l in links) {
            if (linkTypeId != null && l.linkTypeId != linkTypeId) continue
            val lt = ontology.getLinkType(l.linkTypeId) ?: continue
            val fromSource = lt.sourceTypeId == typeId && l.sourceKey == key
            val fromTarget = lt.targetTypeId == typeId && l.targetKey == key
            if (fromSource) {
                if (lt.isBidirectional || direction != Direction.INCOMING) {
                    get(lt.targetTypeId, l.targetKey)?.let { out.add(Neighbour(it, l.linkTypeId, true)) }
                }
            } else if (fromTarget) {
                if (lt.isBidirectional || direction != Direction.OUTGOING) {
                    get(lt.sourceTypeId, l.sourceKey)?.let { out.add(Neighbour(it, l.linkTypeId, lt.isBidirectional)) }
                }
            }
        }
        return out
    }

    /** Read-only copy, so callers holding a returned object cannot mutate stored state. */
    private fun frozen(p: Map<String, Any?>): Map<String, Any?> =
        java.util.Collections.unmodifiableMap(LinkedHashMap(p))

    private fun validateValues(type: ObjectType, properties: Map<String, Any?>) {
        val unknown = properties.keys - type.properties.keys
        if (unknown.isNotEmpty()) {
            throw OntologyValidationException("Unknown properties $unknown for '${type.id}' v${type.version}")
        }
        for (name in type.requiredProperties) {
            if (properties[name] == null) {
                throw OntologyValidationException("'${type.id}' requires '$name'")
            }
        }
        for ((name, value) in properties) {
            if (value == null) continue
            val kind = type.properties.getValue(name)
            if (!kind.accepts(value)) {
                throw OntologyValidationException(
                    "'${type.id}.$name' expects $kind, got ${value::class.simpleName}"
                )
            }
        }
    }
}
