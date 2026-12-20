package com.infinitum.ontology.persist

import com.infinitum.ontology.ObjectStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock

/**
 * Where ontology snapshots live. On Android the app backs this with the encrypted record
 * store (see [of]); [FileOntologyStorage] is the plain-file backend for non-sensitive data.
 */
interface OntologyStorage {
    /** The snapshot stored under [name], or null if there is none. */
    fun read(name: String): ByteArray?

    /** Replaces the snapshot under [name]; must be atomic (old or new, never partial). */
    fun write(name: String, bytes: ByteArray)

    companion object {
        /**
         * Adapts any key/value byte store, e.g.
         * `OntologyStorage.of({ records.get("ontology", it) }, { n, b -> records.put("ontology", n, b) })`
         * for `com.infinitum.crypto.EncryptedRecordStore`, whose writes are already atomic.
         */
        fun of(read: (String) -> ByteArray?, write: (String, ByteArray) -> Unit): OntologyStorage =
            object : OntologyStorage {
                override fun read(name: String) = read(checkName(name))
                override fun write(name: String, bytes: ByteArray) = write(checkName(name), bytes)
            }

        private val NAME = Regex("[A-Za-z0-9_-]{1,64}")

        fun checkName(name: String): String {
            require(NAME.matches(name)) { "snapshot name must match ${NAME.pattern}" }
            return name
        }
    }
}

/**
 * Snapshots as `<name>.ontology.json` files in [directory]: written to a temp file, fsynced and
 * atomically renamed; reads are capped at [maxBytes].
 */
class FileOntologyStorage(
    private val directory: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : OntologyStorage {
    companion object {
        const val DEFAULT_MAX_BYTES = 16L * 1024 * 1024
    }

    override fun read(name: String): ByteArray? {
        val f = fileFor(name)
        if (!f.exists()) return null
        if (!f.isFile) throw IOException("snapshot path is not a regular file")
        val len = f.length()
        if (len > maxBytes) throw IOException("snapshot larger than $maxBytes bytes")
        val bytes = f.readBytes()
        if (bytes.size > maxBytes) throw IOException("snapshot larger than $maxBytes bytes")
        return bytes
    }

    override fun write(name: String, bytes: ByteArray) {
        val f = fileFor(name)
        if (bytes.size > maxBytes) throw IOException("snapshot larger than $maxBytes bytes")
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("cannot create $directory")
        val tmp = File.createTempFile("ontology", ".tmp", directory)
        try {
            FileOutputStream(tmp).use {
                it.write(bytes)
                it.fd.sync()
            }
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            tmp.delete() // no-op after a successful move
        }
    }

    private fun fileFor(name: String) = File(directory, OntologyStorage.checkName(name) + ".ontology.json")
}

/** Saves and loads one named [ObjectStore] snapshot through [storage]. */
class OntologyPersistence(
    private val storage: OntologyStorage,
    private val name: String = "ontology",
) {
    init {
        OntologyStorage.checkName(name)
    }

    fun save(store: ObjectStore) = storage.write(name, OntologySnapshot.encode(store))

    /** The restored store, or null if nothing was saved yet. Damage throws [OntologyPersistenceException]. */
    fun load(clock: Clock = Clock.systemUTC()): ObjectStore? = storage.read(name)?.let { OntologySnapshot.decode(it, clock) }
}
