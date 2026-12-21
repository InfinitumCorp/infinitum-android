package com.infinitum.app

import com.infinitum.crypto.EncryptedRecordStore
import com.infinitum.crypto.Inf512MasterProvider
import com.infinitum.crypto.Inf5Codec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OntologyServiceTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun freshDomainSavesAndRestoresThroughEncryptedStore() {
        val dir = File(tmp.root, "records")
        val master = Inf512MasterProvider.newMaster()
        Inf5Codec.create { master }.use { codec ->
            val svc = OntologyService(EncryptedRecordStore(dir, codec))
            val d = svc.load()
            assertEquals(0, d.store.all("EncryptedRecord").size)
            svc.save(d)
        }
        val files = dir.listFiles()!!
        assertEquals(2, files.size)
        files.forEach { assertFalse(it.readBytes().toString(Charsets.ISO_8859_1).contains("EncryptedRecord")) }
        Inf5Codec.create { master }.use { codec ->
            val d = OntologyService(EncryptedRecordStore(dir, codec)).load()
            assertEquals(0, d.store.all("EncryptedRecord").size)
        }
    }
}
