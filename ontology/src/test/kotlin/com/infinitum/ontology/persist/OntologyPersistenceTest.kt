package com.infinitum.ontology.persist

import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.Direction
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.OntologyValidationException
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.metric.Aggregation
import com.infinitum.ontology.metric.GovernedMetric
import com.infinitum.ontology.metric.GovernedMetricRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class OntologyPersistenceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val t0 = Instant.parse("2026-12-20T10:00:00Z")
    private val clock = Clock.fixed(t0, ZoneOffset.UTC)

    private fun sample(): ObjectStore {
        val o = Ontology()
        o.registerObjectType(
            ObjectType(
                "Vault", 1, createdAt = t0,
                properties = linkedMapOf("vaultId" to PropertyType.STRING, "sizeBytes" to PropertyType.INTEGER),
                tags = mapOf("domain" to "crypto"), description = "encrypted record dir",
            )
        )
        o.registerObjectType(
            ObjectType(
                "Vault", 2, createdAt = t0,
                properties = linkedMapOf(
                    "vaultId" to PropertyType.STRING, "sizeBytes" to PropertyType.INTEGER,
                    "ratio" to PropertyType.DOUBLE, "sealedAt" to PropertyType.TIMESTAMP,
                    "label" to PropertyType.STRING, "strict" to PropertyType.BOOLEAN,
                ),
                tags = mapOf("domain" to "crypto"),
            )
        )
        o.registerObjectType(
            ObjectType("Record", 1, createdAt = t0, properties = linkedMapOf("recordId" to PropertyType.INTEGER, "purpose" to PropertyType.STRING),
                required = setOf("purpose"))
        )
        o.registerLinkType(LinkType("holds", "Vault", "Record", Cardinality.ONE_TO_MANY, description = "vault holds record"))
        o.registerLinkType(LinkType("peer", "Vault", "Vault", Cardinality.MANY_TO_MANY, isBidirectional = true))
        val s = ObjectStore(o, clock)
        s.upsert("Vault", mapOf("vaultId" to "v1", "sizeBytes" to 5_000_000_000L, "ratio" to 0.1 + 0.2,
            "sealedAt" to Instant.parse("2026-12-20T09:59:59.123456789Z"), "label" to "q\"uote\\\n\u0001ünï", "strict" to true))
        s.upsert("Vault", mapOf("vaultId" to "v2", "sizeBytes" to 7, "ratio" to 1.5f, "sealedAt" to 1797770509313L, "label" to null))
        s.upsert("Record", mapOf("recordId" to 1, "purpose" to "token"))
        s.upsert("Record", mapOf("recordId" to 2, "purpose" to "prefs"))
        s.link("holds", "v1", "1")
        s.link("holds", "v1", "2")
        s.link("peer", "v1", "v2")
        o.deprecateObjectType("Record", "use Vault entries")
        return s
    }

    @Test
    fun roundTripKeepsTypesHistoryObjectsLinksAndExactValues() {
        val src = sample()
        val back = OntologySnapshot.decode(OntologySnapshot.encode(src), clock)
        val o = back.ontology

        assertEquals(src.ontology.versionHistory("Vault"), o.versionHistory("Vault"))
        assertEquals(src.ontology.versionHistory("Record"), o.versionHistory("Record"))
        assertTrue(o.getObjectType("Record")!!.deprecated)
        assertEquals(src.ontology.linkTypes(), o.linkTypes())
        for (t in listOf("Vault", "Record")) assertEquals(src.all(t), back.all(t))
        assertEquals(src.links(), back.links())

        val v1 = back.get("Vault", "v1")!!.properties
        assertEquals(5_000_000_000L, v1["sizeBytes"])
        assertEquals(0.1 + 0.2, v1["ratio"])
        assertEquals(Instant.parse("2026-12-20T09:59:59.123456789Z"), v1["sealedAt"])
        assertEquals("q\"uote\\\n\u0001ünï", v1["label"])
        val v2 = back.get("Vault", "v2")!!.properties
        assertEquals(7, v2["sizeBytes"]) // Int stays Int
        assertEquals(1.5f, v2["ratio"])
        assertEquals(1797770509313L, v2["sealedAt"])
        assertTrue(v2.containsKey("label") && v2["label"] == null)
        assertEquals(2, back.get("Vault", "v1")!!.typeVersion)
        assertEquals(t0, back.get("Vault", "v1")!!.updatedAt)

        // Restored store is live: traversal, constraints, metrics and the deprecation rule still hold.
        assertEquals(listOf("v2"), back.neighbours("Vault", "v1", Direction.OUTGOING, "peer").map { it.obj.key })
        assertEquals(listOf("v1"), back.neighbours("Vault", "v2", Direction.OUTGOING, "peer").map { it.obj.key })
        assertThrows(OntologyValidationException::class.java) { back.link("holds", "v2", "1") }
        assertThrows(OntologyValidationException::class.java) { back.upsert("Record", mapOf("recordId" to 3, "purpose" to "x")) }
        val metrics = GovernedMetricRegistry(o)
        metrics.register(GovernedMetric("vault_bytes", "Vault", Aggregation.SUM, property = "sizeBytes"))
        assertEquals(5_000_000_007.0, metrics.evaluate(back, "vault_bytes").rows.single().value!!, 0.0)
    }

    @Test
    fun encodingIsDeterministic() {
        val a = OntologySnapshot.encode(sample())
        val b = OntologySnapshot.encode(OntologySnapshot.decode(a, clock))
        assertArrayEquals(a, b)
    }

    @Test
    fun damagedOrForeignSnapshotsAreRejected() {
        val good = String(OntologySnapshot.encode(sample()), Charsets.UTF_8)
        fun rejects(text: String) = assertThrows(OntologyPersistenceException::class.java) {
            OntologySnapshot.decode(text.toByteArray(Charsets.UTF_8), clock)
        }
        rejects(good.replace("\"v2\"", "\"v3\""))                // checksum
        rejects(good.replace(OntologySnapshot.FORMAT, "other"))   // format
        rejects(good.substring(0, good.length - 1))               // truncated
        rejects(good.replace("\"sha256\":\"", "\"sha256\":\"0"))  // digest itself altered
    }

    @Test
    fun trailingWhitespaceIsFineButTrailingDataIsNot() {
        val good = String(OntologySnapshot.encode(sample()), Charsets.UTF_8)
        OntologySnapshot.decode("$good \n".toByteArray(), clock)
        assertThrows(OntologyPersistenceException::class.java) {
            OntologySnapshot.decode("$good{}".toByteArray(), clock)
        }
        assertThrows(OntologyPersistenceException::class.java) {
            OntologySnapshot.decode(byteArrayOf(0xC3.toByte(), 0x28), clock) // invalid UTF-8
        }
        val deep = "[".repeat(10_000)
        assertThrows(OntologyPersistenceException::class.java) { OntologySnapshot.decode(deep.toByteArray(), clock) }
    }

    @Test
    fun snapshotThatBreaksItsOwnOntologyIsRejectedEvenWithAValidChecksum() {
        // Forge a body whose link breaks ONE_TO_MANY (record 1 held by two vaults), with a correct digest.
        val doc = Json.parse(String(OntologySnapshot.encode(sample()), Charsets.UTF_8)) as Map<*, *>
        @Suppress("UNCHECKED_CAST")
        val body = LinkedHashMap(doc["body"] as Map<String, Any?>)
        body["links"] = (body["links"] as List<*>) + listOf(
            linkedMapOf("linkType" to "holds", "source" to "v2", "target" to "1", "createdAt" to t0.toString())
        )
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(Json.write(body).toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val forged = Json.write(linkedMapOf("format" to OntologySnapshot.FORMAT, "version" to 1L, "sha256" to digest, "body" to body))
        val e = assertThrows(OntologyPersistenceException::class.java) { OntologySnapshot.decode(forged.toByteArray(), clock) }
        assertTrue(e.message!!.contains("Cardinality"))
    }

    @Test
    fun fileStorageRoundTripsAtomicallyAndChecksNames() {
        val dir = File(tmp.root, "a/b")
        val p = OntologyPersistence(FileOntologyStorage(dir), "app")
        assertNull(p.load(clock))
        val src = sample()
        p.save(src)
        src.upsert("Vault", mapOf("vaultId" to "v9"))
        p.save(src)
        val back = p.load(clock)!!
        assertEquals(src.all("Vault"), back.all("Vault"))
        assertEquals(listOf("app.ontology.json"), dir.list()!!.toList()) // no temp files left behind

        assertThrows(IllegalArgumentException::class.java) { OntologyPersistence(FileOntologyStorage(dir), "../x") }
        val small = FileOntologyStorage(dir, maxBytes = 10)
        assertThrows(java.io.IOException::class.java) { small.read("app") }
        assertThrows(java.io.IOException::class.java) { small.write("y", ByteArray(11)) }
    }

    @Test
    fun adapterStorageWorksWithAnyKeyValueStore() {
        val kv = HashMap<String, ByteArray>()
        val p = OntologyPersistence(OntologyStorage.of({ kv[it] }, { n, b -> kv[n] = b }))
        p.save(sample())
        assertEquals(setOf("ontology"), kv.keys)
        assertEquals(4, p.load(clock)!!.let { it.all("Vault").size + it.all("Record").size })
    }
}
