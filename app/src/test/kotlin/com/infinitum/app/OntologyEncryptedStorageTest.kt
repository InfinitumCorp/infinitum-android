package com.infinitum.app

import com.infinitum.crypto.EncryptedRecordStore
import com.infinitum.crypto.Inf512MasterProvider
import com.infinitum.crypto.Inf5Codec
import com.infinitum.crypto.Inf5Exception
import com.infinitum.ontology.Cardinality
import com.infinitum.ontology.LinkType
import com.infinitum.ontology.ObjectStore
import com.infinitum.ontology.ObjectType
import com.infinitum.ontology.Ontology
import com.infinitum.ontology.PropertyType
import com.infinitum.ontology.persist.OntologyPersistence
import com.infinitum.ontology.persist.OntologyStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Ontology snapshots persisted through the app's encrypted record store (inf512-v1 envelopes). */
class OntologyEncryptedStorageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun storage(records: EncryptedRecordStore) =
        OntologyStorage.of({ records.get("ontology", it) }, { n, b -> records.put("ontology", n, b) })

    @Test
    fun snapshotRoundTripsEncrypted_andNeedsTheSameMaster() {
        val dir = File(tmp.root, "records")
        val master = Inf512MasterProvider.newMaster()
        val o = Ontology()
        o.registerObjectType(ObjectType("Record", 1, properties = linkedMapOf("recordId" to PropertyType.STRING, "purpose" to PropertyType.STRING)))
        o.registerObjectType(ObjectType("Vault", 1, properties = linkedMapOf("vaultId" to PropertyType.STRING)))
        o.registerLinkType(LinkType("holds", "Vault", "Record", Cardinality.ONE_TO_MANY))
        val s = ObjectStore(o)
        s.upsert("Vault", mapOf("vaultId" to "main"))
        s.upsert("Record", mapOf("recordId" to "r-secret-marker", "purpose" to "token"))
        s.link("holds", "main", "r-secret-marker")

        Inf5Codec.create { master }.use { codec ->
            OntologyPersistence(storage(EncryptedRecordStore(dir, codec))).save(s)
        }
        val onDisk = dir.listFiles()!!.single().readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(onDisk.contains("r-secret-marker"))
        assertFalse(onDisk.contains("infinitum-ontology-snapshot"))

        Inf5Codec.create { master }.use { codec ->
            val back = OntologyPersistence(storage(EncryptedRecordStore(dir, codec))).load()!!
            assertEquals(s.all("Record"), back.all("Record"))
            assertEquals(s.links(), back.links())
        }
        Inf5Codec.create { Inf512MasterProvider.newMaster() }.use { codec ->
            assertThrows(Inf5Exception::class.java) {
                OntologyPersistence(storage(EncryptedRecordStore(dir, codec))).load()
            }
        }
    }
}
