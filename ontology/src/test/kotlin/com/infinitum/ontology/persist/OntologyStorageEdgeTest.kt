package com.infinitum.ontology.persist

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class OntologyStorageEdgeTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun rejectsMalformedSnapshotNamesOnEveryBackend() {
        val bad = listOf("", "a/b", "a\\b", "..", "a.b", "a b", "ok\n", "\nok", "x".repeat(65), "é")
        val files = FileOntologyStorage(tmp.newFolder())
        val adapter = OntologyStorage.of({ null }, { _, _ -> })
        for (n in bad) {
            assertThrows("read '$n'", IllegalArgumentException::class.java) { files.read(n) }
            assertThrows("write '$n'", IllegalArgumentException::class.java) { files.write(n, byteArrayOf(1)) }
            assertThrows("adapter read '$n'", IllegalArgumentException::class.java) { adapter.read(n) }
            assertThrows("adapter write '$n'", IllegalArgumentException::class.java) { adapter.write(n, byteArrayOf(1)) }
        }
        files.write("x".repeat(64), byteArrayOf(1)) // boundary length is accepted
        files.write("A-z_0-9", byteArrayOf(2))
    }

    @Test
    fun readRefusesNonRegularFileAndOversizeFile() {
        val dir = tmp.newFolder()
        File(dir, "dir.ontology.json").mkdirs()
        val s = FileOntologyStorage(dir, maxBytes = 4)
        assertThrows(IOException::class.java) { s.read("dir") }

        File(dir, "big.ontology.json").writeBytes(ByteArray(5))
        assertThrows(IOException::class.java) { s.read("big") }
        File(dir, "exact.ontology.json").writeBytes(ByteArray(4) { 7 })
        assertArrayEquals(ByteArray(4) { 7 }, s.read("exact"))
        assertNull(s.read("missing"))
    }

    @Test
    fun failedWriteKeepsPreviousSnapshotAndLeavesNoTempFiles() {
        val dir = tmp.newFolder()
        val s = FileOntologyStorage(dir, maxBytes = 8)
        s.write("n", byteArrayOf(1, 2, 3))
        assertThrows(IOException::class.java) { s.write("n", ByteArray(9)) }
        assertArrayEquals(byteArrayOf(1, 2, 3), s.read("n"))
        assertEquals(listOf("n.ontology.json"), dir.list()!!.toList())
    }

    @Test
    fun writeFailsCleanlyWhenDirectoryPathIsAFile() {
        val blocker = tmp.newFile("blocker")
        val s = FileOntologyStorage(File(blocker, "sub"))
        assertThrows(IOException::class.java) { s.write("n", byteArrayOf(1)) }
    }

    @Test
    fun loadingDamagedFileSurfacesPersistenceException() {
        val dir = tmp.newFolder()
        File(dir, "ontology.ontology.json").writeText("not json at all")
        assertThrows(OntologyPersistenceException::class.java) { OntologyPersistence(FileOntologyStorage(dir)).load() }
    }
}
