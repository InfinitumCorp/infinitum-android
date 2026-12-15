package com.infinitum.crypto

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/**
 * Small records (tokens, prefs, config values) persisted as one inf512-v1 GCM envelope per file.
 *
 * Unlike the bare codec, the store is strict in both directions:
 *  - [put] never writes plaintext: without a master (or after [Inf5Codec.close]) it throws.
 *  - [get] never returns unsealed bytes: a file that is not an authentic envelope for that
 *    purpose and id throws [Inf5Exception], so replacing a record with plaintext does not work.
 *
 * File names are SHA-256 of the binding info, so a purpose or id cannot escape [directory].
 * Writes go to a temp file, are fsynced and renamed into place; reads are size-bounded.
 * File system failures surface as [java.io.IOException]. The caller keeps ownership of [codec].
 */
class EncryptedRecordStore internal constructor(
    private val directory: File,
    private val codec: Inf5Codec,
    /** A parameter so tests can observe which directories are made durable. */
    private val syncDir: (File) -> Unit,
) {

    constructor(directory: File, codec: Inf5Codec) :
        this(directory, codec, { Inf512MasterVault.fsyncDirectory(it) })

    companion object {
        /** Largest record [put] accepts. */
        const val MAX_RECORD_LEN = 1024 * 1024

        private const val MAX_ENVELOPE_LEN =
            Inf5.HEADER_LEN + Inf5.SALT_LEN + Inf5.NONCE_LEN + MAX_RECORD_LEN + Inf5.TAG_LEN

        private val RECORD_NAME = Regex("[0-9a-f]{64}\\.inf5")
        private val TEMP_NAME = Regex("record-?[0-9]+\\.tmp")
    }

    /** Stores [value], replacing any previous record under the same purpose and id. */
    fun put(purpose: String, recordId: String, value: ByteArray) {
        val file = fileFor(purpose, recordId)
        requireEncryption()
        if (value.size > MAX_RECORD_LEN) throw Inf5Exception("record larger than $MAX_RECORD_LEN bytes")
        val envelope = codec.seal(purpose, recordId, value) ?: throw Inf5Exception("nothing sealed")

        createDirectory()
        val tmp = File.createTempFile("record", ".tmp", directory)
        try {
            FileOutputStream(tmp).use {
                it.write(envelope)
                it.fd.sync()
            }
            if (!tmp.renameTo(file)) throw Inf5Exception("cannot persist record")
        } finally {
            tmp.delete() // no-op after a successful rename
        }
        syncDir(directory)
    }

    /** The stored value, or null when there is no record under this purpose and id. */
    fun get(purpose: String, recordId: String): ByteArray? {
        val file = fileFor(purpose, recordId)
        requireEncryption()
        val envelope = readBounded(file) ?: return null
        if (!codec.isInf5Envelope(envelope)) throw Inf5Exception("record is not an INF5 envelope")
        return codec.open(purpose, recordId, envelope)
    }

    /** Removes one record; false when there was none. Works without a master. */
    fun remove(purpose: String, recordId: String): Boolean {
        val file = fileFor(purpose, recordId)
        if (!file.delete()) {
            if (file.exists()) throw Inf5Exception("cannot remove record")
            return false
        }
        Inf512MasterVault.fsyncDirectory(directory)
        return true
    }

    /**
     * Removes every record, for sign-out or account removal, plus temp files left by a [put] that
     * was cut short. Other files in [directory] stay. Returns the number of records removed and
     * works without a master. Stop writers first: a concurrent [put] may fail or survive.
     * Throws if anything could not be removed, after trying the rest.
     */
    fun clear(): Int {
        if (!directory.exists()) return 0
        val names = directory.list() ?: throw Inf5Exception("cannot list record dir")
        var removed = 0
        var failed = false
        for (name in names) {
            val isRecord = RECORD_NAME.matches(name)
            if (!isRecord && !TEMP_NAME.matches(name)) continue
            val file = File(directory, name)
            if (file.delete()) {
                if (isRecord) removed++
            } else if (file.exists()) {
                failed = true
            }
        }
        Inf512MasterVault.fsyncDirectory(directory)
        if (failed) throw Inf5Exception("cannot remove every record")
        return removed
    }

    /**
     * Creates [directory] and any missing parents, then syncs the parent of each one so the new
     * entries survive power loss. Done before writing, so a failed write cannot skip it.
     */
    private fun createDirectory() {
        val missing = generateSequence(directory.absoluteFile) { it.parentFile }
            .takeWhile { !it.isDirectory }
            .toList()
        if (!directory.mkdirs() && !directory.isDirectory) throw Inf5Exception("cannot create record dir")
        missing.forEach { dir -> dir.parentFile?.let(syncDir) }
    }

    private fun requireEncryption() {
        if (!codec.enabled) throw Inf5Exception("record store needs an open codec with a master key")
    }

    private fun fileFor(purpose: String, recordId: String): File {
        // An unpaired surrogate would hash as '?' and name another record's file.
        val utf8 = Charsets.UTF_8.newEncoder()
        if (!utf8.canEncode(purpose) || !utf8.canEncode(recordId)) {
            throw Inf5Exception("unpaired surrogate not allowed in info fields")
        }
        val info = Inf5.info(Inf5Codec.PRODUCT, purpose, recordId) // rejects '|'
        val digest = MessageDigest.getInstance("SHA-256").digest(info.toByteArray(Charsets.UTF_8))
        return File(directory, digest.joinToString("") { "%02x".format(it.toInt() and 0xff) } + ".inf5")
    }

    /**
     * The file's bytes, or null when there is no file. Reads at most one byte past the limit,
     * however large the file is or grows. The size comes from the open channel, not the path,
     * so a concurrent [put] or [remove] cannot make a healthy record look damaged.
     */
    private fun readBounded(file: File): ByteArray? = try {
        val path = file.toPath()
        // Checked before opening: opening a FIFO would block.
        if (!Files.readAttributes(path, BasicFileAttributes::class.java).isRegularFile) {
            throw Inf5Exception("record path is not a regular file")
        }
        FileChannel.open(path, StandardOpenOption.READ).use { channel ->
            val length = channel.size()
            if (length > MAX_ENVELOPE_LEN) throw Inf5Exception("record file too large")
            val buffer = ByteBuffer.allocate(length.toInt() + 1)
            while (buffer.hasRemaining()) {
                if (channel.read(buffer) < 0) break
            }
            if (buffer.position() > length) throw Inf5Exception("record file changed while reading")
            buffer.array().copyOf(buffer.position())
        }
    } catch (_: NoSuchFileException) {
        null
    }
}
