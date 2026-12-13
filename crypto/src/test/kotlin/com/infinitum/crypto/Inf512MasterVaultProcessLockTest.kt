package com.infinitum.crypto

import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Identity wrap: these tests are about file locking, not about the wrapping cipher. */
private object PlainWrap : Inf512MasterProvider.KeyWrap {
    override fun seal(plaintext: ByteArray) = plaintext.copyOf()
    override fun open(wrapped: ByteArray) = wrapped.copyOf()
}

/** Entry point of the second JVM: `<master file> <ready marker> <result file>`. */
object VaultChildProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        File(args[1]).writeText("ready")
        File(args[2]).writeBytes(Inf512MasterVault.getOrCreate(File(args[0]), PlainWrap))
    }
}

class Inf512MasterVaultProcessLockTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun startChild(master: File, ready: File, result: File): Process =
        ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path,
            "-cp", System.getProperty("java.class.path"),
            VaultChildProcess::class.java.name,
            master.absolutePath, ready.absolutePath, result.absolutePath,
        ).inheritIO().start()

    private fun awaitFile(f: File) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!f.exists()) {
            check(System.nanoTime() < deadline) { "timed out waiting for ${f.name}" }
            Thread.sleep(10)
        }
    }

    @Test
    fun secondProcessWaitsForTheCreatorAndReadsItsMaster() {
        val dir = tmp.newFolder("inf512")
        val master = File(dir, "master.bin")
        val ready = tmp.root.resolve("ready")
        val result = tmp.root.resolve("result")
        val ours = ByteArray(Inf5.MASTER_LEN) { it.toByte() }
        var child: Process? = null
        try {
            RandomAccessFile(tmp.root.resolve("inf512.lock"), "rw").use { raf ->
                val lock = raf.channel.lock() // play the process that is mid-creation
                child = startChild(master, ready, result)
                awaitFile(ready)
                assertFalse("child must block on the lock", child!!.waitFor(2, TimeUnit.SECONDS))
                assertFalse("child must not create a master", master.exists())
                master.writeBytes(Inf512MasterVault.FILE_MAGIC + Inf512MasterVault.u32Be(ours.size) + ours)
                lock.release()
            }
            assertTrue(child!!.waitFor(30, TimeUnit.SECONDS))
            assertEquals(0, child!!.exitValue())
            assertArrayEquals(ours, result.readBytes())
        } finally {
            child?.destroyForcibly()
        }
    }

    @Test
    fun nestedCreationLockDoesNotThrow() {
        val master = File(tmp.root, "inf512/master.bin")
        val made = Inf512MasterVault.withCreationLock(master) {
            Inf512MasterVault.getOrCreate(master, PlainWrap)
        }
        assertArrayEquals(made, Inf512MasterVault.getOrCreate(master, PlainWrap))
    }

    @Test
    fun lockIsReleasedAfterAFailedCreation() {
        val master = File(tmp.root, "inf512/master.bin")
        val broken = object : Inf512MasterProvider.KeyWrap {
            override fun seal(plaintext: ByteArray): ByteArray = throw Inf5Exception("seal failed")
            override fun open(wrapped: ByteArray) = wrapped
        }
        assertTrue(runCatching { Inf512MasterVault.getOrCreate(master, broken) }.isFailure)
        RandomAccessFile(tmp.root.resolve("inf512.lock"), "rw").use { raf ->
            val lock = raf.channel.tryLock()
            assertTrue("lock still held", lock != null)
            lock!!.release()
        }
        assertEquals(Inf5.MASTER_LEN, Inf512MasterVault.getOrCreate(master, PlainWrap).size)
    }

    @Test
    fun existingMasterIsReadWithoutALockFile() {
        val master = File(tmp.newFolder("inf512"), "master.bin")
        val ours = ByteArray(Inf5.MASTER_LEN) { 7 }
        master.writeBytes(Inf512MasterVault.FILE_MAGIC + Inf512MasterVault.u32Be(ours.size) + ours)
        assertArrayEquals(ours, Inf512MasterVault.getOrCreate(master, PlainWrap))
        assertFalse(tmp.root.resolve("inf512.lock").exists())
    }
}
