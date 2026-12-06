package com.infinitum.crypto

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Exercises [Inf512MasterVault] (wrap/persist/unwrap over the IFM1 layout) with a plain
 * AES-256-GCM key — the exact code path [Inf512MasterProvider.getOrCreate] runs on device,
 * minus AndroidKeyStore itself (a device service; software-backed under Robolectric but not
 * present on every CI JVM). The keystore glue is exercised by instrumented tests in-app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Inf512MasterProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** AES-256-GCM KeyWrap identical to Inf512MasterProvider.keystoreWrap() but with a JVM key. */
    private fun jvmWrap(): Pair<Inf512MasterProvider.KeyWrap, SecretKey> {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256)
        val key = kg.generateKey()
        val wrap = object : Inf512MasterProvider.KeyWrap {
            override fun seal(plaintext: ByteArray): ByteArray {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, key)
                return c.iv + c.doFinal(plaintext)
            }
            override fun open(wrapped: ByteArray): ByteArray {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped.copyOfRange(0, 12)))
                return c.doFinal(wrapped, 12, wrapped.size - 12)
            }
        }
        return wrap to key
    }

    @Test fun vault_provision_persistsAcrossCalls_sameMaster() {
        val dir = File(context.filesDir, "inf512-test-${System.nanoTime()}")
        val f = File(dir, "master.bin")
        val (wrap, _) = jvmWrap()
        val first = Inf512MasterProvider.getOrCreateFor(f, wrap)
        assertNotNull(first)
        assertEquals(Inf5.MASTER_LEN, first!!.size)
        // Second call must unwrap the persisted master, not mint a new one.
        val second = Inf512MasterProvider.getOrCreateFor(f, wrap)
        assertArrayEquals(first, second)
    }

    @Test fun vault_wrapKeyLost_returnsNull_dataStaysConfidential() {
        val dir = File(context.filesDir, "inf512-test-${System.nanoTime()}")
        val f = File(dir, "master.bin")
        val m1 = Inf512MasterProvider.getOrCreateFor(f, jvmWrap().first)
        assertNotNull(m1)
        // Wrap key lost (keystore invalidated): the persisted blob can no longer be opened.
        // Honest behaviour is null — never silently re-provision under a different master.
        val lostWrap = jvmWrap().first
        assertNull(Inf512MasterProvider.getOrCreateFor(f, lostWrap))
    }

    @Test fun vault_corruptFile_isRejected_notSilentlyReprovisioned() {
        val dir = File(context.filesDir, "inf512-test-${System.nanoTime()}")
        val f = File(dir, "master.bin")
        f.parentFile!!.mkdirs(); f.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(Inf512MasterProvider.getOrCreateFor(f, jvmWrap().first))
    }

    @Test fun vault_fileLayout_hasIFM1Magic_andFullBlob() {
        val dir = File(context.filesDir, "inf512-test-${System.nanoTime()}")
        val f = File(dir, "master.bin")
        Inf512MasterProvider.getOrCreateFor(f, jvmWrap().first)
        assertTrue(f.exists())
        val raw = f.readBytes()
        assertArrayEquals(Inf512MasterVault.FILE_MAGIC, raw.copyOfRange(0, 4))
        val len = Inf512MasterVault.readU32Be(raw, 4)
        assertEquals(raw.size - 8, len)
        // AES-GCM blob: 12-byte iv + 64-byte master + 16-byte tag.
        assertEquals(12 + Inf5.MASTER_LEN + 16, len)
    }

    @Test fun codec_endToEnd_withProvisionedMaster_throughRealPath() {
        val dir = File(context.filesDir, "inf512-test-${System.nanoTime()}")
        val (wrap, _) = jvmWrap()
        val c = Inf5Codec.create { Inf512MasterProvider.getOrCreateFor(File(dir, "master.bin"), wrap) }
        assertTrue(c.enabled)
        val secret = "device-sealed".toByteArray()
        val env = c.seal("records", "rec-1", secret)!!
        assertTrue(c.isInf5Envelope(env))
        assertArrayEquals(secret, c.open("records", "rec-1", env))
    }

    @Test fun provider_deviceEntryPoint_neverThrows_returnsNullOrMaster() {
        // On Robolectric, AndroidKeyStore may or may not resolve; either way this must not throw.
        val result = Inf512MasterProvider.getOrCreate(context)
        assertTrue(result == null || result.size == Inf5.MASTER_LEN)
    }
}
