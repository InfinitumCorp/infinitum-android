package com.infinitum.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * inf512-v1 master key provisioning for infinitum-android.
 *
 * A 64-byte master ([Inf5.MASTER_LEN], generated with [Inf5.randomMaster]) is created once
 * per device, wrapped by an AndroidKeyStore AES-256-GCM key ("inf512-master-wrap") that never
 * leaves secure storage, and persisted at `<filesDir>/inf512/master.bin` in the "IFM1" layout:
 *
 *   "IFM1" | u32 wrapped length (big endian) | AES-GCM blob (iv || ciphertext+tag)
 *
 * The unwrapped 64-byte master is never written to disk and never logged. Losing the
 * AndroidKeyStore key (device reset, keystore invalidation) loses the master and therefore
 * every envelope sealed under it — accepted for at-rest confidentiality.
 *
 * If provisioning fails, [getOrCreate] returns null; [Inf5Codec] then falls back to plaintext
 * with one logged warning. On devices where AndroidKeyStore is unavailable (instrumented JVM
 * tests, Robolectric), inject any AES-256 [SecretKey] through [getOrCreateFor] — the wrap,
 * persistence and unwrap logic is shared and unit-tested.
 */
object Inf512MasterProvider {
    private const val TAG = "Inf512Master"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val WRAP_ALIAS = "inf512-master-wrap"
    const val MASTER_DIR = "inf512"
    const val MASTER_FILE = "master.bin"

    /** Seals/opens the 64-byte inf512 master with an already-trusted local key. */
    interface KeyWrap {
        fun seal(plaintext: ByteArray): ByteArray
        fun open(wrapped: ByteArray): ByteArray
    }

    fun masterFile(context: Context): File =
        File(File(context.filesDir, MASTER_DIR), MASTER_FILE)

    /** Device entry point: AndroidKeyStore-backed wrap key, or null when it cannot be provisioned. */
    fun getOrCreate(context: Context): ByteArray? = try {
        // keystoreWrap() is inside the lock too: two concurrent first runs (threads or
        // processes) would otherwise each generate the alias, and the second would orphan a
        // master wrapped by the first.
        val file = masterFile(context)
        Inf512MasterVault.withCreationLock(file) {
            Inf512MasterVault.getOrCreate(file, keystoreWrap(file))
        }
    } catch (e: Exception) {
        Log.w(TAG, "inf512 master unavailable: ${e.javaClass.simpleName}: ${e.message}")
        null
    }

    /** Test/instrumented entry point with an explicit wrap key (any AES-256-GCM key). */
    fun getOrCreateFor(file: File, wrap: KeyWrap): ByteArray? =
        try { Inf512MasterVault.getOrCreate(file, wrap) } catch (_: Exception) { null }

    /** For tests only: fresh random master without touching storage. */
    fun newMaster(): ByteArray = ByteArray(Inf5.MASTER_LEN).also { SecureRandom().nextBytes(it) }

    // -------------------------------------------------------- AndroidKeyStore glue

    private fun keystoreWrap(file: File): KeyWrap {
        val keystore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keystore.getEntry(WRAP_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        val secret = selectWrapKey(file, existing) { generateWrapKey(keystore) }
        return object : KeyWrap {
            override fun seal(plaintext: ByteArray): ByteArray {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, secret)
                return c.iv + c.doFinal(plaintext)
            }
            override fun open(wrapped: ByteArray): ByteArray {
                if (wrapped.size < 12 + 16) throw Inf5Exception("bad wrap blob")
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, wrapped.copyOfRange(0, 12)))
                return c.doFinal(wrapped, 12, wrapped.size - 12)
            }
        }
    }

    /**
     * The [existing] wrap key, or a generated one only while no master has been persisted.
     * Generating under an alias replaces whatever it held, so doing that next to an existing
     * master (whose lookup may have failed only for this launch) would lose the master for good.
     */
    internal fun selectWrapKey(file: File, existing: SecretKey?, generate: () -> SecretKey): SecretKey {
        if (existing != null) return existing
        if (file.exists()) throw Inf5Exception("wrap key unavailable for existing master")
        return generate()
    }

    private fun generateWrapKey(keystore: KeyStore): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                WRAP_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}

/**
 * Wrap-persist-unwrap core over the IFM1 file layout. Pure JVM logic: all Android-specific
 * behaviour lives in [Inf512MasterProvider.keystoreWrap].
 *
 * Concurrency: [getOrCreate] is serialized within the process, and first-time creation also
 * holds an exclusive file lock (`inf512.lock`, beside the master's directory, which itself
 * only ever holds the master), so concurrent first access from several
 * threads or processes of the same app yields one master.
 *
 * Durability: the blob is written to a temp file, fsynced, then renamed into place, and the
 * master's directory and that directory's parent are fsynced (best effort) so the new entries
 * survive power loss. An existing master file is never overwritten or deleted, even when it
 * is corrupt.
 */
object Inf512MasterVault {
    val FILE_MAGIC = byteArrayOf(0x49, 0x46, 0x4d, 0x31) // "IFM1"

    /**
     * Upper bound on a master file we are willing to read. A genuine IFM1 file is
     * 8 + 12 (IV) + 64 (master) + 16 (tag) = 100 bytes; 4 KiB leaves room for other wraps
     * while keeping a corrupt or planted multi-GB file from exhausting the heap (an
     * OutOfMemoryError is not an Exception and would escape the provider's fallback).
     */
    const val MAX_FILE_LEN = 4096L

    /** Lock files this process holds. Guarded by the object monitor. */
    private val heldLocks = HashSet<String>()

    /** What `File.createTempFile(file.name, ".tmp")` in [persist] appends to the master's name. */
    private val TEMP_SUFFIX = Regex("-?[0-9]+\\.tmp")

    /**
     * Runs [block] while no other thread or process can be creating [file]. Once the file
     * exists it is only ever read (it appears by atomic rename), so no file lock is taken and
     * an existing master stays readable even if a lock file cannot be created. Reentrant.
     */
    @Synchronized
    internal fun <T> withCreationLock(file: File, block: () -> T): T {
        if (file.exists()) return block()
        val dir = file.parentFile ?: throw Inf5Exception("no parent dir")
        // Re-check isDirectory: another process may create the directory between the two calls.
        if (!dir.mkdirs() && !dir.isDirectory) throw Inf5Exception("cannot create ${dir.name} dir")
        val lockFile = File(dir.absoluteFile.parentFile, "${dir.name}.lock")
        val path = lockFile.absolutePath
        // A second FileLock on the same file in one JVM throws, so nested calls skip it.
        if (path in heldLocks) return block()
        RandomAccessFile(lockFile, "rw").use { raf ->
            val lock = raf.channel.lock() // blocks until any other process releases it
            heldLocks.add(path)
            try {
                return block()
            } finally {
                heldLocks.remove(path)
                lock.release()
            }
        }
    }

    fun getOrCreate(file: File, wrap: Inf512MasterProvider.KeyWrap): ByteArray =
        getOrCreate(file, wrap) { fsyncDirectory(it) }

    /** [syncDir] is a parameter so tests can observe when directories are made durable. */
    @Synchronized
    internal fun getOrCreate(file: File, wrap: Inf512MasterProvider.KeyWrap,
                             syncDir: (File) -> Unit): ByteArray = withCreationLock(file) {
        // Checked under the lock: another process may have created the master while we waited.
        if (file.exists()) load(file, wrap) else create(file, wrap, syncDir)
    }

    /**
     * Flushes a directory's entries (a rename or mkdir) to storage. Best effort: returns false
     * where the platform cannot open or sync a directory, which must not fail provisioning.
     */
    internal fun fsyncDirectory(dir: File): Boolean = try {
        FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        true
    } catch (_: IOException) {
        false
    }

    private fun load(file: File, wrap: Inf512MasterProvider.KeyWrap): ByteArray {
        if (!file.isFile) throw Inf5Exception("master path is not a regular file")
        if (file.length() > MAX_FILE_LEN) throw Inf5Exception("corrupt master file size")
        val raw = file.readBytes()
        if (raw.size > MAX_FILE_LEN) throw Inf5Exception("corrupt master file size")
        if (raw.size <= 8 || !raw.copyOfRange(0, 4).contentEquals(FILE_MAGIC)) {
            throw Inf5Exception("corrupt master file magic")
        }
        val len = ((raw[4].toInt() and 0xff) shl 24) or ((raw[5].toInt() and 0xff) shl 16) or
            ((raw[6].toInt() and 0xff) shl 8) or (raw[7].toInt() and 0xff)
        // Compare against the remaining size: `8 + len` can overflow on a corrupt header.
        if (len <= 0 || len != raw.size - 8) throw Inf5Exception("corrupt master file length")
        val master = wrap.open(raw.copyOfRange(8, 8 + len))
        if (master.size != Inf5.MASTER_LEN) {
            master.fill(0) // whatever the wrap produced, it is key material we will not use
            throw Inf5Exception("unwrapped master is not 64 bytes")
        }
        return master
    }

    private fun create(file: File, wrap: Inf512MasterProvider.KeyWrap,
                       syncDir: (File) -> Unit): ByteArray {
        val dir = file.parentFile ?: throw Inf5Exception("no parent dir")
        removeStaleTemps(file, dir)
        val master = Inf5.randomMaster()
        try {
            val blob = wrap.seal(master)
            persist(file, dir, FILE_MAGIC + u32Be(blob.size) + blob)
            syncDir(dir) // the rename
            dir.absoluteFile.parentFile?.let(syncDir) // the directory itself, new on first run
        } catch (t: Throwable) {
            // Not persisted, so never returned: wipe it rather than leave it for the GC.
            master.fill(0)
            throw t
        }
        return master
    }

    /**
     * Deletes temp files left by a [create] whose process was killed before the rename. Each
     * holds a wrapped master that was never returned, so nothing is sealed under it. Only call
     * while no master exists and the creation lock is held: no other writer can own one then.
     * Best effort; a leftover does not stop provisioning.
     */
    private fun removeStaleTemps(file: File, dir: File) {
        dir.listFiles()?.forEach {
            if (it.name.startsWith(file.name) && TEMP_SUFFIX.matches(it.name.removePrefix(file.name))) {
                it.delete()
            }
        }
    }

    private fun persist(file: File, dir: File, content: ByteArray) {
        val tmp = File.createTempFile(file.name, ".tmp", dir)
        try {
            FileOutputStream(tmp).use {
                it.write(content)
                it.fd.sync()
            }
            if (!tmp.renameTo(file)) throw Inf5Exception("cannot persist master")
        } finally {
            tmp.delete() // no-op after a successful rename
        }
    }

    fun u32Be(v: Int): ByteArray =
        byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    fun readU32Be(b: ByteArray, off: Int = 0): Int =
        ((b[off].toInt() and 0xff) shl 24) or ((b[off + 1].toInt() and 0xff) shl 16) or
            ((b[off + 2].toInt() and 0xff) shl 8) or (b[off + 3].toInt() and 0xff)
}
