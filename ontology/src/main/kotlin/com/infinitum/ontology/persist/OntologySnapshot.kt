package com.infinitum.ontology.persist

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkInstance
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyObject
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException

/** A snapshot could not be read: wrong format, damaged, or not valid against its own ontology. */
class OntologyPersistenceException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Serializes an [ObjectStore] together with its [Ontology] (every object type version, link
 * types, objects and links) as UTF-8 JSON, and restores it.
 *
 * Restoring replays type history through the normal registry checks and re-validates every
 * object and link (property types, required values, cardinality), so a snapshot can never
 * produce a store that the live API would have refused. Metadata (type versions, timestamps)
 * is kept. Property values are tagged with their runtime kind, so Int vs Long, Float vs Double
 * and Instant vs epoch-millis timestamps come back exactly as written.
 *
 * The body carries a SHA-256 digest, which catches accidental damage on plain file storage;
 * it is not a security control (use an encrypted [OntologyStorage] for that).
 */
object OntologySnapshot {
    const val FORMAT = "infinitum-ontology-snapshot"
    const val VERSION = 1L

    fun encode(store: ObjectStore): ByteArray {
        val o = store.ontology
        val body = linkedMapOf<String, Any?>(
            "objectTypes" to o.objectTypes().flatMap { o.versionHistory(it.id) }.map(::typeJson),
            "linkTypes" to o.linkTypes().map(::linkTypeJson),
            "objects" to o.objectTypes().flatMap { store.all(it.id) }.map(::objectJson),
            "links" to store.links().map {
                linkedMapOf("linkType" to it.linkTypeId, "source" to it.sourceKey, "target" to it.targetKey,
                    "createdAt" to it.createdAt.toString())
            },
        )
        val doc = linkedMapOf("format" to FORMAT, "version" to VERSION, "sha256" to digest(Json.write(body)), "body" to body)
        return Json.write(doc).toByteArray(Charsets.UTF_8)
    }

    /** Rebuilds a fresh [Ontology] and [ObjectStore] from [bytes]. */
    fun decode(bytes: ByteArray, clock: Clock = Clock.systemUTC()): ObjectStore {
        try {
            val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
            val doc = Json.parse(text).asMap("snapshot")
            if (doc["format"] != FORMAT) throw bad("not an ontology snapshot")
            if (doc["version"] != VERSION) throw bad("unsupported snapshot version ${doc["version"]}")
            val body = doc["body"].asMap("body")
            if (doc["sha256"] != digest(Json.write(body))) throw bad("snapshot checksum mismatch")

            val ontology = Ontology()
            body["objectTypes"].asList("objectTypes").forEach { ontology.registerObjectType(readType(it.asMap("objectType"))) }
            body["linkTypes"].asList("linkTypes").forEach { ontology.restoreLinkType(readLinkType(it.asMap("linkType"))) }
            val store = ObjectStore(ontology, clock)
            for (it in body["objects"].asList("objects")) {
                val m = it.asMap("object")
                val typeId = m.str("typeId")
                val props = LinkedHashMap<String, Any?>()
                m["properties"].asMap("properties").forEach { (k, v) -> props[k] = untag(v) }
                store.restore(OntologyObject(typeId, m.str("key"), m.long("typeVersion").toInt(), props, m.instant("updatedAt")))
            }
            for (it in body["links"].asList("links")) {
                val m = it.asMap("link")
                store.restoreLink(LinkInstance(m.str("linkType"), m.str("source"), m.str("target"), m.instant("createdAt")))
            }
            return store
        } catch (e: OntologyPersistenceException) {
            throw e
        } catch (e: OntologyValidationException) {
            throw OntologyPersistenceException("snapshot violates its ontology: ${e.message}", e)
        } catch (e: java.nio.charset.CharacterCodingException) {
            throw OntologyPersistenceException("snapshot is not UTF-8", e)
        } catch (e: IllegalArgumentException) {
            throw OntologyPersistenceException("malformed snapshot: ${e.message}", e)
        }
    }

    private fun typeJson(t: ObjectType) = linkedMapOf(
        "id" to t.id, "version" to t.version.toLong(), "createdAt" to t.createdAt.toString(),
        "properties" to t.properties.map { (k, v) -> listOf(k, v.name) },
        "primaryKey" to t.primaryKey, "required" to t.required.toList(),
        "description" to t.description, "tags" to LinkedHashMap(t.tags),
        "deprecated" to t.deprecated, "deprecationNote" to t.deprecationNote,
    )

    private fun readType(m: Map<String, Any?>): ObjectType {
        val props = LinkedHashMap<String, PropertyType>()
        for (p in m["properties"].asList("properties")) {
            val pair = p.asList("property")
            if (pair.size != 2) throw bad("property entry must be [name, type]")
            val name = pair[0] as? String ?: throw bad("property name must be a string")
            if (props.containsKey(name)) throw bad("duplicate property '$name'")
            props[name] = enumOf<PropertyType>(pair[1], "property type")
        }
        return ObjectType(
            id = m.str("id"), version = m.long("version").toInt(), createdAt = m.instant("createdAt"),
            properties = props, primaryKey = m.str("primaryKey"),
            required = m["required"].asList("required").map { it as? String ?: throw bad("required entry") }.toSet(),
            description = m.str("description"),
            tags = m["tags"].asMap("tags").mapValues { (_, v) -> v as? String ?: throw bad("tag value") },
            deprecated = m["deprecated"] as? Boolean ?: throw bad("deprecated must be boolean"),
            deprecationNote = m["deprecationNote"]?.let { it as? String ?: throw bad("deprecationNote") },
        )
    }

    private fun linkTypeJson(l: LinkType) = linkedMapOf(
        "id" to l.id, "source" to l.sourceTypeId, "target" to l.targetTypeId,
        "cardinality" to l.cardinality.name, "bidirectional" to l.isBidirectional, "description" to l.description,
    )

    private fun readLinkType(m: Map<String, Any?>) = LinkType(
        m.str("id"), m.str("source"), m.str("target"), enumOf<Cardinality>(m["cardinality"], "cardinality"),
        m["bidirectional"] as? Boolean ?: throw bad("bidirectional must be boolean"), m.str("description"),
    )

    private fun objectJson(o: OntologyObject) = linkedMapOf(
        "typeId" to o.typeId, "key" to o.key, "typeVersion" to o.typeVersion.toLong(),
        "updatedAt" to o.updatedAt.toString(),
        "properties" to o.properties.mapValuesTo(LinkedHashMap()) { (_, v) -> tag(v) },
    )

    private fun tag(v: Any?): Any? = when (v) {
        null -> null
        is String -> listOf("s", v)
        is Boolean -> listOf("b", v)
        is Int -> listOf("i", v.toLong())
        is Long -> listOf("l", v)
        is Double -> listOf("d", v.toString())
        is Float -> listOf("f", v.toString())
        is Instant -> listOf("ts", v.toString())
        else -> throw IllegalArgumentException("cannot persist ${v::class.simpleName}")
    }

    private fun untag(v: Any?): Any? {
        if (v == null) return null
        val l = v.asList("value")
        if (l.size != 2) throw bad("tagged value must be [kind, value]")
        val x = l[1]
        return when (l[0]) {
            "s" -> x as? String
            "b" -> x as? Boolean
            "i" -> (x as? Long)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            "l" -> x as? Long
            "d" -> (x as? String)?.toDoubleOrNull()?.takeIf { it.isFinite() }
            "f" -> (x as? String)?.toFloatOrNull()?.takeIf { it.isFinite() }
            "ts" -> (x as? String)?.let(::parseInstant)
            else -> throw bad("unknown value kind ${l[0]}")
        } ?: throw bad("bad ${l[0]} value")
    }

    private fun digest(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun bad(msg: String) = OntologyPersistenceException(msg)

    private fun parseInstant(s: String): Instant = try {
        Instant.parse(s)
    } catch (e: DateTimeParseException) {
        throw OntologyPersistenceException("bad timestamp '$s'", e)
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asMap(what: String): Map<String, Any?> = this as? Map<String, Any?> ?: throw bad("$what must be an object")
    private fun Any?.asList(what: String): List<Any?> = this as? List<Any?> ?: throw bad("$what must be an array")
    private fun Map<String, Any?>.str(k: String): String = this[k] as? String ?: throw bad("'$k' must be a string")
    private fun Map<String, Any?>.long(k: String): Long {
        val v = this[k] as? Long ?: throw bad("'$k' must be an integer")
        if (v !in 1..Int.MAX_VALUE) throw bad("'$k' out of range")
        return v
    }
    private fun Map<String, Any?>.instant(k: String): Instant = parseInstant(str(k))

    private inline fun <reified E : Enum<E>> enumOf(v: Any?, what: String): E =
        enumValues<E>().firstOrNull { it.name == v } ?: throw bad("unknown $what '$v'")
}
