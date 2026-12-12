package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Persistence safety of [Inf512MasterVault]: one master per device, no partial files.
 * Pure JVM; the wrap is an identity/failing fake because the cipher is not under test here
 * (the real AES-GCM wrap path is covered by Inf512MasterProviderTest).
 */
class Inf512MasterVaultTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Identity wrap; [sealDelayMs] widens the first-provision race window. */
    private fun fakeWrap(sealDelayMs: Long = 0) = object : Inf512MasterProvider.KeyWrap {
        override fun seal(plaintext: ByteArray): ByteArray {
            Thread.sleep(sealDelayMs)
            return plaintext.copyOf()
        }
        override fun open(wrapped: ByteArray): ByteArray = wrapped.copyOf()
    }

    private fun masterFile() = File(File(tmp.root, "inf512"), "master.bin")

    @Test fun concurrentFirstAccess_everyCallerGetsThePersistedMaster() {
        val f = masterFile()
        val wrap = fakeWrap(sealDelayMs = 50)
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val start = CountDownLatch(1)
            val results = List(threads) {
                pool.submit<ByteArray> {
                    start.await()
                    Inf512MasterVault.getOrCreate(f, wrap)
                }
            }
            start.countDown()
            val masters = results.map { it.get(30, TimeUnit.SECONDS) }
            val persisted = Inf512MasterVault.getOrCreate(f, wrap)
            masters.forEach { assertArrayEquals(persisted, it) }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun provision_leavesOnlyTheMasterFile() {
        val f = masterFile()
        Inf512MasterVault.getOrCreate(f, fakeWrap())
        assertEquals(listOf("master.bin"), f.parentFile!!.list()!!.toList())
    }

    @Test fun failedWrite_leavesNoMasterAndNoTempFile() {
        val f = masterFile()
        val failing = object : Inf512MasterProvider.KeyWrap {
            override fun seal(plaintext: ByteArray): ByteArray = throw Inf5Exception("wrap failed")
            override fun open(wrapped: ByteArray): ByteArray = wrapped
        }
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, failing) }
        assertEquals(emptyList<String>(), f.parentFile!!.list()!!.toList())
    }

    @Test fun trailingBytes_areRejected_andFileIsLeftUntouched() {
        val f = masterFile()
        Inf512MasterVault.getOrCreate(f, fakeWrap())
        f.appendBytes(byteArrayOf(0))
        val before = f.readBytes()
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, fakeWrap()) }
        assertArrayEquals(before, f.readBytes())
    }

    @Test fun oversizedLengthField_isRejectedAsCorrupt() {
        val f = masterFile()
        f.parentFile!!.mkdirs()
        f.writeBytes(Inf512MasterVault.FILE_MAGIC + Inf512MasterVault.u32Be(Int.MAX_VALUE) + ByteArray(8))
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, fakeWrap()) }
    }
}
