package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class EncryptedRecordStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    private val master = Inf512MasterProvider.newMaster()
    private val codec = Inf5Codec.create { master }
    private val secret = "record-store-secret-value".toByteArray()

    private val dir: File by lazy { File(tmp.root, "records") }
    private val store by lazy { EncryptedRecordStore(dir, codec) }

    private fun onlyFile(): File = dir.listFiles()!!.single()

    @Test
    fun putGet_roundTripsAcrossInstances_withoutPlaintextOnDisk() {
        store.put("token", "user-1", secret)

        assertFalse(String(onlyFile().readBytes(), Charsets.ISO_8859_1).contains(String(secret)))
        Inf5Codec.create { master }.use { again ->
            assertArrayEquals(secret, EncryptedRecordStore(dir, again).get("token", "user-1"))
        }
    }

    @Test
    fun put_makesEveryNewDirectoryLevelDurable() {
        val nested = File(tmp.root, "a/b/records")
        val synced = mutableListOf<File>()
        val nestedStore = EncryptedRecordStore(nested, codec) { synced += it.absoluteFile }

        nestedStore.put("token", "user-1", secret)

        // Each new directory is an entry in its parent, which has to be synced to keep it.
        val expected = listOf(nested, File(tmp.root, "a/b"), File(tmp.root, "a"), tmp.root)
        assertEquals(expected.map { it.absoluteFile }.toSet(), synced.toSet())

        synced.clear()
        nestedStore.put("token", "user-2", secret)
        assertEquals(listOf(nested.absoluteFile), synced)
    }

    @Test
    fun put_replacesRecord_andLeavesNoTempFile() {
        store.put("prefs", "theme", secret)
        store.put("prefs", "theme", ByteArray(0))

        assertArrayEquals(ByteArray(0), store.get("prefs", "theme"))
        assertTrue(onlyFile().name.endsWith(".inf5"))
    }

    @Test
    fun missingAndRemovedRecords() {
        assertNull(store.get("token", "nobody"))
        assertFalse(store.remove("token", "nobody"))

        store.put("token", "user-1", secret)
        assertTrue(store.remove("token", "user-1"))
        assertNull(store.get("token", "user-1"))
    }

    @Test
    fun removeAndClear_makeDeletionsDurable() {
        val synced = mutableListOf<File>()
        val observed = EncryptedRecordStore(dir, codec) { synced += it }
        observed.put("token", "user-1", secret)
        observed.put("token", "user-2", secret)

        synced.clear()
        assertTrue(observed.remove("token", "user-1"))
        assertEquals(listOf(dir), synced)

        synced.clear()
        assertEquals(1, observed.clear())
        assertEquals(listOf(dir), synced)
    }

    @Test
    fun clear_removesTheRestAndSyncsBeforeReportingAFailure() {
        val synced = mutableListOf<File>()
        val observed = EncryptedRecordStore(dir, codec) { synced += it }
        observed.put("token", "user-1", secret)
        // A non-empty directory under a record name cannot be deleted.
        val stuck = File(dir, "0".repeat(64) + ".inf5")
        assertTrue(File(stuck, "child").mkdirs())

        synced.clear()
        assertThrows(Inf5Exception::class.java) { observed.clear() }

        assertEquals(listOf(stuck), dir.listFiles()!!.toList())
        assertEquals(listOf(dir), synced)
    }

    @Test
    fun pathLikeIds_stayInsideTheDirectory() {
        store.put("token", "../../escape", secret)

        assertEquals(dir, onlyFile().parentFile)
        assertEquals(listOf("records"), tmp.root.list()!!.toList())
        assertArrayEquals(secret, store.get("token", "../../escape"))
    }

    @Test
    fun get_rejectsPlaintextPlantedOverARecord() {
        store.put("token", "user-1", secret)
        onlyFile().writeBytes("attacker-token".toByteArray())

        assertThrows(Inf5Exception::class.java) { store.get("token", "user-1") }
    }

    @Test
    fun get_rejectsAnotherRecordsEnvelope() {
        store.put("token", "user-1", secret)
        val first = onlyFile()
        store.put("token", "user-2", "other".toByteArray())
        val second = dir.listFiles()!!.single { it != first }
        second.writeBytes(first.readBytes())

        assertThrows(Inf5Exception::class.java) { store.get("token", "user-2") }
    }

    @Test
    fun oversizedValuesAndFiles_areRejected() {
        assertThrows(Inf5Exception::class.java) {
            store.put("blob", "big", ByteArray(EncryptedRecordStore.MAX_RECORD_LEN + 1))
        }
        val max = ByteArray(EncryptedRecordStore.MAX_RECORD_LEN) { 1 }
        store.put("blob", "big", max)
        assertArrayEquals(max, store.get("blob", "big"))

        RandomAccessFile(onlyFile(), "rw").use { it.setLength(it.length() + 1) }
        assertThrows(Inf5Exception::class.java) { store.get("blob", "big") }
    }

    @Test
    fun withoutMaster_orAfterClose_nothingIsWrittenOrRead() {
        val fallback = EncryptedRecordStore(dir, Inf5Codec.create { null })
        assertThrows(Inf5Exception::class.java) { fallback.put("token", "user-1", secret) }
        assertFalse(dir.exists())

        store.put("token", "user-1", secret)
        assertThrows(Inf5Exception::class.java) { fallback.get("token", "user-1") }
        codec.close()
        assertThrows(Inf5Exception::class.java) { store.get("token", "user-1") }
        assertThrows(Inf5Exception::class.java) { store.put("token", "user-1", secret) }
    }

    @Test
    fun ambiguousIds_areRejected() {
        for (bad in listOf("a|b", "a\uD800")) {
            assertThrows(Inf5Exception::class.java) { store.put("token", bad, secret) }
            assertThrows(Inf5Exception::class.java) { store.get("token", bad) }
            assertThrows(Inf5Exception::class.java) { store.remove(bad, "id") }
        }
    }

    /** A record that is replaced or removed mid-read must not look corrupt to the reader. */
    @Test
    fun get_duringConcurrentPutAndRemove_returnsAWholeValueOrNull() {
        val short = ByteArray(16) { 1 }
        val long = ByteArray(4096) { 2 }
        val done = AtomicBoolean(false)
        val writerFailure = AtomicReference<Throwable>()
        val writer = thread {
            try {
                while (!done.get()) {
                    store.put("token", "user-1", short)
                    store.put("token", "user-1", long)
                    store.remove("token", "user-1")
                }
            } catch (t: Throwable) {
                writerFailure.set(t)
            }
        }
        try {
            repeat(20_000) {
                val value = store.get("token", "user-1")
                assertTrue(value == null || value.contentEquals(short) || value.contentEquals(long))
            }
        } finally {
            done.set(true)
            writer.join()
        }
        assertNull(writerFailure.get())
    }

    @Test
    fun clear_removesRecordsAndLeftoverTempFiles_butNothingElse() {
        store.put("token", "user-1", secret)
        store.put("prefs", "theme", secret)
        val leftover = File(dir, "record123456.tmp").apply { writeBytes(secret) }
        val foreign = listOf("notes.txt", "record.tmp", "other.inf5").map {
            File(dir, it).apply { writeText("keep") }
        }

        assertEquals(2, store.clear())

        assertFalse(leftover.exists())
        assertEquals(foreign.map { it.name }.sorted(), dir.list()!!.sorted())
        assertNull(store.get("token", "user-1"))
        assertNull(store.get("prefs", "theme"))
    }

    @Test
    fun clear_worksWithoutAMaster_andOnAMissingDirectory() {
        assertEquals(0, store.clear())
        assertFalse(dir.exists())

        store.put("token", "user-1", secret)
        codec.close()
        assertEquals(1, store.clear())
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun clear_reportsAFailure_afterRemovingEverythingElse() {
        store.put("token", "user-1", secret)
        val stuck = onlyFile()
        store.put("token", "user-2", secret)
        // A non-empty directory under a record name cannot be deleted.
        assertTrue(stuck.delete())
        assertTrue(File(stuck, "child").mkdirs())

        assertThrows(Inf5Exception::class.java) { store.clear() }
        assertEquals(listOf(stuck.name), dir.list()!!.toList())
    }

    @Test
    fun clear_rejectsAPathThatIsNotADirectory() {
        dir.writeText("not a directory")

        assertThrows(Inf5Exception::class.java) { store.clear() }
        assertTrue(dir.isFile)
    }

    @Test
    fun get_rejectsADirectoryAtTheRecordPath() {
        store.put("token", "user-1", secret)
        val file = onlyFile()
        assertTrue(file.delete())
        assertTrue(file.mkdir())

        assertThrows(Inf5Exception::class.java) { store.get("token", "user-1") }
    }
}
