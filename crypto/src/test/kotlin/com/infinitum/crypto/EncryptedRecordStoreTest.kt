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
    fun get_rejectsADirectoryAtTheRecordPath() {
        store.put("token", "user-1", secret)
        val file = onlyFile()
        assertTrue(file.delete())
        assertTrue(file.mkdir())

        assertThrows(Inf5Exception::class.java) { store.get("token", "user-1") }
    }
}
