package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

/**
 * Hostile or damaged storage around [Inf512MasterVault]: oversize files must be rejected
 * before they are read, non-file paths must not be treated as a master, and every master
 * that is not handed back to the caller must be wiped.
 */
class Inf512MasterVaultHardeningTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun masterFile() = File(File(tmp.root, "inf512"), "master.bin")

    private class RecordingWrap(
        val onSeal: (ByteArray) -> ByteArray = { it.copyOf() },
        val onOpen: (ByteArray) -> ByteArray = { it.copyOf() },
    ) : Inf512MasterProvider.KeyWrap {
        var sealed: ByteArray? = null
        var opened: ByteArray? = null
        var openCalls = 0
        override fun seal(plaintext: ByteArray): ByteArray { sealed = plaintext; return onSeal(plaintext) }
        override fun open(wrapped: ByteArray): ByteArray {
            openCalls++
            return onOpen(wrapped).also { opened = it }
        }
    }

    @Test fun fileOneByteOverCap_isRejectedWithoutUnwrapping_andLeftUntouched() {
        val f = masterFile()
        f.parentFile!!.mkdirs()
        val body = (Inf512MasterVault.MAX_FILE_LEN - 8 + 1).toInt()
        f.writeBytes(Inf512MasterVault.FILE_MAGIC + Inf512MasterVault.u32Be(body) + ByteArray(body))
        val before = f.readBytes()
        val wrap = RecordingWrap()
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, wrap) }
        assertEquals(0, wrap.openCalls)
        assertArrayEquals(before, f.readBytes())
    }

    @Test fun fileExactlyAtCap_isStillRead() {
        val f = masterFile()
        f.parentFile!!.mkdirs()
        val body = (Inf512MasterVault.MAX_FILE_LEN - 8).toInt()
        f.writeBytes(Inf512MasterVault.FILE_MAGIC + Inf512MasterVault.u32Be(body) + ByteArray(body) { it.toByte() })
        val wrap = RecordingWrap(onOpen = { it.copyOfRange(0, Inf5.MASTER_LEN) })
        val master = Inf512MasterVault.getOrCreate(f, wrap)
        assertEquals(1, wrap.openCalls)
        assertArrayEquals(ByteArray(Inf5.MASTER_LEN) { it.toByte() }, master)
    }

    @Test fun hugeSparseFile_failsWithInf5Exception_notOutOfMemory() {
        val f = masterFile()
        f.parentFile!!.mkdirs()
        RandomAccessFile(f, "rw").use {
            it.write(Inf512MasterVault.FILE_MAGIC)
            it.setLength(3L * 1024 * 1024 * 1024) // sparse: no real disk use
        }
        try {
            assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, RecordingWrap()) }
            assertEquals(3L * 1024 * 1024 * 1024, f.length())
        } finally {
            f.delete()
        }
    }

    @Test fun masterPathIsADirectory_isRejected_andNotRemoved() {
        val f = masterFile()
        assertTrue(f.mkdirs())
        File(f, "keep").writeText("user data")
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, RecordingWrap()) }
        assertTrue(f.isDirectory)
        assertEquals("user data", File(f, "keep").readText())
    }

    @Test fun wrongSizeUnwrap_isWipedBeforeRejecting() {
        val f = masterFile()
        Inf512MasterVault.getOrCreate(f, RecordingWrap())
        val wrap = RecordingWrap(onOpen = { ByteArray(32) { 0x5a } })
        assertThrows(Inf5Exception::class.java) { Inf512MasterVault.getOrCreate(f, wrap) }
        val leaked = assertNotNullAndGet(wrap.opened)
        assertTrue("rejected unwrap output must be zeroed", leaked.all { it == 0.toByte() })
    }

    @Test fun failedSeal_wipesTheFreshMaster_andPropagatesTheOriginalError() {
        val f = masterFile()
        val boom = IllegalStateException("keystore exploded")
        val wrap = RecordingWrap(onSeal = { throw boom })
        val thrown = assertThrows(IllegalStateException::class.java) { Inf512MasterVault.getOrCreate(f, wrap) }
        assertTrue(thrown === boom)
        val master = assertNotNullAndGet(wrap.sealed)
        assertEquals(Inf5.MASTER_LEN, master.size)
        assertTrue("unpersisted master must be zeroed", master.all { it == 0.toByte() })
        assertFalse(f.exists())
    }

    @Test fun successfulProvision_returnsTheMasterThatWasSealed_unwiped() {
        val f = masterFile()
        val wrap = RecordingWrap()
        val master = Inf512MasterVault.getOrCreate(f, wrap)
        assertTrue(master === wrap.sealed)
        assertFalse(master.all { it == 0.toByte() })
        assertArrayEquals(master, Inf512MasterVault.getOrCreate(f, RecordingWrap()))
    }

    private fun assertNotNullAndGet(b: ByteArray?): ByteArray { assertNotNull(b); return b!! }
}
