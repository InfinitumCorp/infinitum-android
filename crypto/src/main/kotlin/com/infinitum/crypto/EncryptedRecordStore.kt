package com.infinitum.crypto

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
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
class EncryptedRecordStore(private val directory: File, private val codec: Inf5Codec) {

    companion object {
        /** Largest record [put] accepts. */
        const val MAX_RECORD_LEN = 1024 * 1024

        private const val MAX_ENVELOPE_LEN =
            Inf5.HEADER_LEN + Inf5.SALT_LEN + Inf5.NONCE_LEN + MAX_RECORD_LEN + Inf5.TAG_LEN
    }

    /** Stores [value], replacing any previous record under the same purpose and id. */
    fun put(purpose: String, recordId: String, value: ByteArray) {
        val file = fileFor(purpose, recordId)
        requireEncryption()
        if (value.size > MAX_RECORD_LEN) throw Inf5Exception("record larger than $MAX_RECORD_LEN bytes")
        val envelope = codec.seal(purpose, recordId, value) ?: throw Inf5Exception("nothing sealed")

        val created = !directory.isDirectory
        if (!directory.mkdirs() && !directory.isDirectory) throw Inf5Exception("cannot create record dir")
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
        Inf512MasterVault.fsyncDirectory(directory)
        if (created) directory.absoluteFile.parentFile?.let { Inf512MasterVault.fsyncDirectory(it) }
    }

    /** The stored value, or null when there is no record under this purpose and id. */
    fun get(purpose: String, recordId: String): ByteArray? {
        val file = fileFor(purpose, recordId)
        requireEncryption()
        if (!file.exists()) return null
        val envelope = readBounded(file)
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

    /** Reads at most one byte past the limit, however large the file is or grows. */
    private fun readBounded(file: File): ByteArray {
        if (!file.isFile) throw Inf5Exception("record path is not a regular file")
        val length = file.length()
        if (length > MAX_ENVELOPE_LEN) throw Inf5Exception("record file too large")
        val buffer = ByteArray(length.toInt() + 1)
        var read = 0
        FileInputStream(file).use {
            while (read < buffer.size) {
                val n = it.read(buffer, read, buffer.size - read)
                if (n < 0) break
                read += n
            }
        }
        if (read > length) throw Inf5Exception("record file changed while reading")
        return buffer.copyOf(read)
    }
}
