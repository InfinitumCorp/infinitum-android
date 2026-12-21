package com.infinitum.ontology.persist

import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Snapshots with a correct checksum but a structurally bad body must fail as OntologyPersistenceException. */
class OntologySnapshotForgedTest {
    private val t0 = Instant.parse("2026-12-20T10:00:00Z")
    private val clock = Clock.fixed(t0, ZoneOffset.UTC)

    private fun good(): Map<String, Any?> {
        val o = Ontology()
        o.registerObjectType(
            ObjectType("Vault", 1, createdAt = t0, properties = linkedMapOf("vaultId" to PropertyType.STRING, "size" to PropertyType.INTEGER))
        )
        val s = ObjectStore(o, clock)
        s.upsert("Vault", mapOf("vaultId" to "v1", "size" to 7))
        return Json.parse(String(OntologySnapshot.encode(s), Charsets.UTF_8)) as Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    private fun forge(edit: (MutableMap<String, Any?>) -> Unit): ByteArray {
        val body = LinkedHashMap(good()["body"] as Map<String, Any?>)
        edit(body)
        val digest = MessageDigest.getInstance("SHA-256").digest(Json.write(body).toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return Json.write(linkedMapOf("format" to OntologySnapshot.FORMAT, "version" to 1L, "sha256" to digest, "body" to body))
            .toByteArray()
    }

    @Suppress("UNCHECKED_CAST")
    private fun withObject(change: (MutableMap<String, Any?>) -> Unit): ByteArray = forge { body ->
        val objs = (body["objects"] as List<Map<String, Any?>>).map { LinkedHashMap(it) }
        change(objs.single())
        body["objects"] = objs
    }

    private fun rejects(bytes: ByteArray) {
        assertThrows(OntologyPersistenceException::class.java) { OntologySnapshot.decode(bytes, clock) }
    }

    @Test
    fun unforgedBaselineDecodes() {
        OntologySnapshot.decode(withObject { }, clock)
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun badValueTagsAreRejected() {
        rejects(withObject { it["properties"] = linkedMapOf("vaultId" to listOf("s", "v1"), "size" to listOf("x", 1L)) })
        rejects(withObject { it["properties"] = linkedMapOf("vaultId" to listOf("s", "v1"), "size" to listOf("i", 5_000_000_000L)) })
        rejects(withObject { it["properties"] = linkedMapOf("vaultId" to listOf("s", "v1"), "size" to listOf("i")) })
        rejects(withObject { it["properties"] = linkedMapOf("vaultId" to "v1") })
        rejects(withObject { it["properties"] = linkedMapOf("vaultId" to listOf("d", "NaN")) })
    }

    @Test
    fun badMetadataIsRejected() {
        rejects(withObject { it["updatedAt"] = "yesterday" })
        rejects(withObject { it["typeVersion"] = 9L })
        rejects(withObject { it["typeVersion"] = 0L })
        rejects(withObject { it["key"] = "other" })
        rejects(withObject { it["typeId"] = "Nope" })
        rejects(forge { it["objectTypes"] = "none" })
        rejects(forge { it.remove("links") })
    }
}
