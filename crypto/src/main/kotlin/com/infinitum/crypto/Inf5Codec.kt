package com.infinitum.crypto

import android.util.Log
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * inf512-v1 codec facade for infinitum-android.
 *
 * Wraps the vendored reference ([Inf5], [Xts]) behind the two operations product code uses:
 *
 *  - [seal]/[open]  — AES-256-GCM envelopes for records, messages, tokens, prefs and config
 *    values. The [recordId] is bound into the HKDF info string so an envelope captured for
 *    one record cannot be replayed against another purpose or id.
 *  - [sealFile]/[openFile] — AES-256-XTS + HMAC-SHA-512 envelopes for files and local DB
 *    pages (>= 16 bytes). The [sector] (or a stable offset/page number) becomes the XTS tweak.
 *
 * Migration: [migrateToGcm] seals legacy/plaintext blobs on read-or-write; data that already
 * carries a valid INF5 header passes through untouched (same semantics as the TypeScript
 * `migrateToGcm`). Only call it on data you know is legacy or current.
 *
 * Fallback ([create]/[createAndWipe] only; [createEncryptedAndWipe] throws instead):
 * constructed without a master (provisioning failed), every method stores/returns
 * plaintext unchanged and logs ONE warning. The one exception: [open]/[openFile] throw
 * [Inf5Exception] for an INF5 envelope (intact or damaged), because it cannot be opened and
 * ciphertext must never be returned as data. A null plaintext stays null through every path.
 *
 * Data with no legacy form should be read with [openSealed]/[openSealedFile], which never
 * return unauthenticated bytes.
 *
 * Errors: every rejection from this class (bad input, short/tampered envelope, wrong sector,
 * '|' or an unpaired surrogate in a purpose/id, closed codec) is an [Inf5Exception]; no IllegalStateException /
 * IllegalArgumentException / AEADBadTagException leaks to callers.
 *
 * This class never returns partial state: any authentication failure throws [Inf5Exception]
 * from [open]/[openFile]/[migrateToGcm]; callers must treat that as "data lost", not as
 * "return@live it unauthenticated".
 *
 * Lifetime: the codec owns a private copy of the master. [close] zeroes that copy; every
 * later call throws [Inf5Exception] ("codec closed") instead of silently sealing under an
 * all-zero key or falling back to plaintext. Operations hold a read lock and [close] takes
 * the write lock, so closing never wipes the key underneath an in-flight seal/open.
 */
class Inf5Codec private constructor(private val master: ByteArray?) : AutoCloseable {

    @Volatile private var warned = false
    @Volatile private var closed = false
    private val lock = ReentrantReadWriteLock()

    val enabled: Boolean get() = master != null && !closed

    /** True once [close] has run; the codec can no longer seal or open anything. */
    val isClosed: Boolean get() = closed

    /** Zeroes the codec's master copy. Idempotent. */
    override fun close() {
        lock.write {
            if (closed) return
            closed = true
            master?.fill(0)
        }
    }

    /** Runs [block] under the read lock after checking the codec is still open. */
    private inline fun <T> live(block: () -> T): T = lock.read {
        if (closed) throw Inf5Exception("codec closed")
        block()
    }

    companion object {
        private const val TAG = "Inf512Master"
        const val PRODUCT = "infinitum-android"

        /** Largest envelope [sealFile] produces: header, salt, tweak, one full data unit, MAC. */
        private const val MAX_FILE_ENVELOPE =
            Inf5.HEADER_LEN + Inf5.SALT_LEN + Inf5.TWEAK_LEN + Xts.MAX_DATA_UNIT + Inf5.MAC_LEN

        /**
         * Standard entry point; provisioned master or plaintext fallback.
         *
         * The master is copied, so a caller that later wipes or reuses its own array cannot
         * silently change the key this codec seals under (which would make every envelope
         * written afterwards unopenable). A master that is not exactly [Inf5.MASTER_LEN]
         * bytes is rejected here with [Inf5Exception] instead of failing on every later call.
         */
        fun create(masterProvider: () -> ByteArray?): Inf5Codec {
            val m = masterProvider()
            if (m == null) {
                Log.w(TAG, "inf512-v1: no master key configured; storing PLAINTEXT")
                return Inf5Codec(null)
            }
            if (m.size != Inf5.MASTER_LEN) throw Inf5Exception("master must be ${Inf5.MASTER_LEN} bytes")
            return Inf5Codec(m.copyOf())
        }

        /**
         * [create] for a provider that hands over a fresh array, such as
         * [Inf512MasterProvider.getOrCreate]: that array is zeroed before this returns (or
         * throws), so the codec's copy, wiped by [close], is the only one left behind.
         * Use [create] when the caller still needs its own master afterwards.
         */
        fun createAndWipe(masterProvider: () -> ByteArray?): Inf5Codec {
            val m = masterProvider()
            try {
                return create { m }
            } finally {
                m?.fill(0)
            }
        }

        /**
         * [createAndWipe] without the plaintext fallback, for data that must never be stored
         * unsealed (tokens, wallet data): when the provider has no master this throws
         * [Inf5Exception] instead of returning a codec whose seal methods hand plaintext back.
         */
        fun createEncryptedAndWipe(masterProvider: () -> ByteArray?): Inf5Codec =
            createAndWipe { masterProvider() ?: throw Inf5Exception("no master key") }
    }

    private fun warnOnce() {
        if (!warned) {
            warned = true
            Log.w(TAG, "inf512-v1: operating WITHOUT encryption (no master key)")
        }
    }

    /**
     * HKDF info for one record. An unpaired surrogate has no UTF-8 encoding and would be
     * replaced by '?', giving distinct ids the same key, so it is rejected. The check lives
     * here to keep the vendored [Inf5] close to upstream (see third_party/UPSTREAM.md).
     */
    private fun bindingInfo(purpose: String, id: String): String {
        val utf8 = Charsets.UTF_8.newEncoder()
        if (!utf8.canEncode(purpose) || !utf8.canEncode(id)) {
            throw Inf5Exception("unpaired surrogate not allowed in info fields")
        }
        return Inf5.info(PRODUCT, purpose, id)
    }

    // ------------------------------------------------------------------ GCM

    /** Seals under a fresh random salt and nonce. */
    fun seal(purpose: String, recordId: String, plaintext: ByteArray?): ByteArray? =
        live { sealLocked(purpose, recordId, plaintext, null) }

    /**
     * Deterministic seal for test vectors only. Module-internal because reusing a salt and nonce
     * under one master and info repeats a GCM (key, nonce) pair.
     */
    internal fun seal(purpose: String, recordId: String, plaintext: ByteArray?, salt: ByteArray,
                      nonce: ByteArray): ByteArray? =
        live { sealLocked(purpose, recordId, plaintext, salt to nonce) }

    /** Caller must hold the read lock (via [live]). */
    private fun sealLocked(purpose: String, recordId: String, plaintext: ByteArray?,
                           fixed: Pair<ByteArray, ByteArray>?): ByteArray? {
        if (plaintext == null) return null
        if (master == null) { warnOnce(); return plaintext }
        val info = bindingInfo(purpose, recordId)
        return if (fixed == null) Inf5.sealGcm(master, info, plaintext)
        else Inf5.sealGcm(master, info, plaintext, fixed.first, fixed.second)
    }

    /**
     * Migrates legacy data: plaintext in -> sealed envelope out; already-sealed INF5
     * envelope in -> returned untouched; null -> null. A valid header is NOT authenticated
     * here ([open] does that); a damaged header throws.
     */
    fun migrateToGcm(purpose: String, recordId: String, data: ByteArray?): ByteArray? =
        live { migrateLocked(purpose, recordId, data) }

    /** Caller must hold the read lock (via [live]). */
    private fun migrateLocked(purpose: String, recordId: String, data: ByteArray?): ByteArray? {
        if (data == null) return null
        if (master == null) { warnOnce(); return data }
        if (isInf5Envelope(data)) return data
        rejectCorruptEnvelope(data) // never double-wrap a damaged envelope as "legacy"
        return sealLocked(purpose, recordId, data, null)
    }

    fun open(purpose: String, recordId: String, envelope: ByteArray?): ByteArray? = live {
        if (envelope == null) return@live null
        if (master == null) return@live passThroughUnsealed(envelope)
        if (!isInf5Envelope(envelope)) {
            rejectCorruptEnvelope(envelope)
            // Pre-inf512 plaintext encountered while reading: return as-is so old rows still work;
            // the next write migrates them via migrateToGcm.
            return@live envelope
        }
        return@live Inf5.openGcm(master, bindingInfo(purpose, recordId), envelope)
    }

    /**
     * [open] for data that was only ever written sealed (tokens, wallet data): there is no
     * legacy or plaintext pass-through. Anything but an authentic GCM envelope, including
     * plaintext planted in its place, throws [Inf5Exception], as does a codec with no master.
     */
    fun openSealed(purpose: String, recordId: String, envelope: ByteArray): ByteArray = live {
        requireSealed(envelope)
        open(purpose, recordId, envelope)!!
    }

    /** Caller must hold the read lock (via [live]). */
    private fun requireSealed(blob: ByteArray) {
        if (master == null) throw Inf5Exception("no master key")
        if (!isInf5Envelope(blob)) throw Inf5Exception("not an INF5 envelope")
    }

    // ------------------------------------------------------------------ XTS+HMAC (files / DB pages)

    fun sealFile(purpose: String, fileId: String, sector: Long, plaintext: ByteArray): ByteArray = live {
        if (master == null) { warnOnce(); return@live plaintext }
        // Inf5Exception (not IllegalStateException) so codec callers catch one error type.
        if (plaintext.size < 16) throw Inf5Exception("XTS requires >= 16 bytes of data")
        // Fail before HKDF/allocation; Xts.crypt enforces the same IEEE 1619 cap.
        if (plaintext.size > Xts.MAX_DATA_UNIT) throw Inf5Exception("file sector larger than ${Xts.MAX_DATA_UNIT} bytes")
        return@live Xts.seal(master, bindingInfo(purpose, fileId),
            plaintext, Xts.tweakFromSector(sector))
    }

    fun openFile(purpose: String, fileId: String, sector: Long, envelope: ByteArray): ByteArray = live {
        if (master == null) return@live passThroughUnsealed(envelope)
        if (!isInf5Envelope(envelope)) {
            rejectCorruptEnvelope(envelope)
            return@live envelope // legacy file, migrated on next write by caller
        }
        if (envelope.size < 8 + Inf5.SALT_LEN + Inf5.TWEAK_LEN) throw Inf5Exception("short")
        // Reject what sealFile cannot have written before Xts.open copies and MACs it: the
        // OutOfMemoryError from a huge planted file would escape callers' Inf5Exception handling.
        if (envelope.size > MAX_FILE_ENVELOPE) throw Inf5Exception("file envelope too large")
        checkHeaderAlg(envelope, expected = Inf5.ALG_XTS)
        // The tweak is stored in the envelope; verify it matches the declared sector so a
        // sealed page cannot be silently reinterpreted at another offset.
        val storedTweak = envelope.copyOfRange(8 + Inf5.SALT_LEN, 8 + Inf5.SALT_LEN + Inf5.TWEAK_LEN)
        if (!storedTweak.contentEquals(Xts.tweakFromSector(sector))) {
            throw Inf5Exception("sector mismatch")
        }
        return@live Xts.open(master, bindingInfo(purpose, fileId), envelope)
    }

    /** [openFile] without the legacy or plaintext pass-through; see [openSealed]. */
    fun openSealedFile(purpose: String, fileId: String, sector: Long, envelope: ByteArray): ByteArray = live {
        requireSealed(envelope)
        openFile(purpose, fileId, sector, envelope)
    }

    /**
     * Read path without a master: legacy/plaintext blobs pass through. An envelope sealed on an
     * earlier launch cannot be opened, and its ciphertext must not be handed back as user data.
     */
    private fun passThroughUnsealed(blob: ByteArray): ByteArray {
        if (isInf5Envelope(blob)) throw Inf5Exception("no master key")
        rejectCorruptEnvelope(blob)
        warnOnce()
        return blob
    }

    private fun checkHeaderAlg(env: ByteArray, expected: Int) {
        if (env[5].toInt() != expected) throw Inf5Exception("wrong algorithm")
    }

    // ------------------------------------------------------------------

    internal fun isInf5Envelope(b: ByteArray): Boolean = try {
        parseHeaderAlg(b) != null
    } catch (_: Exception) {
        false
    }

    /**
     * True when [b] starts with the INF5 magic and was evidently written by inf512 (the v1
     * version byte, or the v1 kdf and flags bytes) but does NOT parse as a valid header. Such
     * data must never be handed back as "legacy plaintext": that would return ciphertext as
     * user data and let an attacker downgrade an envelope by flipping one header byte. Checking
     * kdf/flags as well covers a changed version byte. A bare "INF5" value or text such as
     * "INF5 release notes" is left alone because it is a plausible legacy plaintext.
     */
    internal fun looksLikeDamagedEnvelope(b: ByteArray): Boolean {
        if (b.size < 5 || b[0] != 0x49.toByte() || b[1] != 0x4e.toByte() || b[2] != 0x46.toByte() ||
            b[3] != 0x35.toByte() || isInf5Envelope(b)) return false
        return b[4].toInt() == 1 ||
            (b.size >= Inf5.HEADER_LEN && b[6].toInt() == 1 && b[7].toInt() == 0)
    }

    private fun rejectCorruptEnvelope(b: ByteArray) {
        if (looksLikeDamagedEnvelope(b)) throw Inf5Exception("corrupt INF5 header")
    }

    private fun parseHeaderAlg(b: ByteArray): Int? {
        if (b.size < Inf5.HEADER_LEN) throw Inf5Exception("short")
        val magicOk = b[0] == 0x49.toByte() && b[1] == 0x4e.toByte() && b[2] == 0x46.toByte() && b[3] == 0x35.toByte()
        if (!magicOk) throw Inf5Exception("bad magic")
        if (b[4].toInt() != 1 || b[6].toInt() != 1 || b[7].toInt() != 0) throw Inf5Exception("unsupported")
        return when (b[5].toInt()) {
            Inf5.ALG_GCM -> Inf5.ALG_GCM
            Inf5.ALG_XTS -> Inf5.ALG_XTS
            else -> throw Inf5Exception("unsupported alg")
        }
    }
}
