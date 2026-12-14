package com.infinitum.crypto

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A rename or mkdir is only durable once its directory is fsynced. Losing the master's entry to
 * a power cut after data was sealed under it would make that data unreadable.
 */
class Inf512MasterVaultDurabilityTest {
    @get:Rule val tmp = TemporaryFolder()

    private val wrap = object : Inf512MasterProvider.KeyWrap {
        override fun seal(plaintext: ByteArray) = plaintext.copyOf()
        override fun open(wrapped: ByteArray) = wrapped.copyOf()
    }

    private fun masterFile() = File(File(tmp.root, "inf512"), "master.bin")

    @Test fun provisioning_syncsTheMasterDirThenItsParent_afterTheMasterIsInPlace() {
        val f = masterFile()
        val synced = mutableListOf<Pair<File, Boolean>>()
        Inf512MasterVault.getOrCreate(f, wrap) { synced.add(it.absoluteFile to f.exists()) }
        assertEquals(
            listOf(f.parentFile!!.absoluteFile to true, tmp.root.absoluteFile to true),
            synced,
        )
    }

    @Test fun readingAnExistingMaster_syncsNothing() {
        val f = masterFile()
        Inf512MasterVault.getOrCreate(f, wrap)
        val synced = mutableListOf<File>()
        Inf512MasterVault.getOrCreate(f, wrap) { synced.add(it) }
        assertEquals(emptyList<File>(), synced)
    }

    @Test fun failedProvisioning_syncsNothing() {
        val failing = object : Inf512MasterProvider.KeyWrap {
            override fun seal(plaintext: ByteArray): ByteArray = throw Inf5Exception("wrap failed")
            override fun open(wrapped: ByteArray) = wrapped
        }
        val synced = mutableListOf<File>()
        val result = runCatching { Inf512MasterVault.getOrCreate(masterFile(), failing) { synced.add(it) } }
        assertTrue(result.isFailure)
        assertEquals(emptyList<File>(), synced)
    }

    @Test fun fsyncDirectory_worksOnARealDirectory() {
        // Windows cannot open a directory as a channel; Android and Linux can.
        assumeFalse(System.getProperty("os.name").startsWith("Windows"))
        assertTrue(Inf512MasterVault.fsyncDirectory(tmp.root))
    }

    @Test fun fsyncDirectory_reportsFailureInsteadOfThrowing() {
        assertFalse(Inf512MasterVault.fsyncDirectory(File(tmp.root, "missing")))
    }
}
