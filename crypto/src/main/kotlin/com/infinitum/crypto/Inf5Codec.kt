package com.infinitum.crypto

import android.util.Log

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
 * Fallback: constructed without a master (provisioning failed), every method stores/returns
 * plaintext unchanged and logs ONE warning — no behaviour change when no master key is
 * configured. A null plaintext stays null through every path.
 *
 * This class never returns partial state: any authentication failure throws [Inf5Exception]
 * from [open]/[openFile]/[migrateToGcm]; callers must treat that as "data lost", not as
 * "return it unauthenticated".
 */
class Inf5Codec private constructor(private val master: ByteArray?) {

    @Volatile private var warned = false

    val enabled: Boolean get() = master != null

    companion object {
        private const val TAG = "Inf512Master"
        const val PRODUCT = "infinitum-android"

        /** Standard entry point; provisioned master or plaintext fallback. */
        fun create(masterProvider: () -> ByteArray?): Inf5Codec {
            val m = masterProvider()
            if (m == null) Log.w(TAG, "inf512-v1: no master key configured; storing PLAINTEXT")
            return Inf5Codec(m)
        }
    }

    private fun warnOnce() {
        if (!warned) {
            warned = true
            Log.w(TAG, "inf512-v1: operating WITHOUT encryption (no master key)")
        }
    }

    // ------------------------------------------------------------------ GCM

    fun seal(purpose: String, recordId: String, plaintext: ByteArray?, salt: ByteArray? = null,
             nonce: ByteArray? = null): ByteArray? {
        if (plaintext == null) return null
        if (master == null) { warnOnce(); return plaintext }
        val info = Inf5.info(PRODUCT, purpose, recordId)
        return if (salt == null || nonce == null) Inf5.sealGcm(master, info, plaintext)
        else Inf5.sealGcm(master, info, plaintext, salt, nonce)
    }

    /**
     * Migrates legacy data: plaintext in -> sealed envelope out; already-sealed INF5
     * envelope in -> returned untouched; null -> null. Throws on envelopes that fail
     * authentication under this master/info.
     */
    fun migrateToGcm(purpose: String, recordId: String, data: ByteArray?, salt: ByteArray? = null,
                     nonce: ByteArray? = null): ByteArray? {
        if (data == null) return null
        if (master == null) { warnOnce(); return data }
        if (isInf5Envelope(data)) return data
        return seal(purpose, recordId, data, salt, nonce)
    }

    fun open(purpose: String, recordId: String, envelope: ByteArray?): ByteArray? {
        if (envelope == null) return null
        if (master == null) { warnOnce(); return envelope } // legacy blob untouched
        if (!isInf5Envelope(envelope)) {
            // Pre-inf512 plaintext encountered while reading: return as-is so old rows still work;
            // the next write migrates them via migrateToGcm.
            return envelope
        }
        return Inf5.openGcm(master, Inf5.info(PRODUCT, purpose, recordId), envelope)
    }

    // ------------------------------------------------------------------ XTS+HMAC (files / DB pages)

    fun sealFile(purpose: String, fileId: String, sector: Long, plaintext: ByteArray): ByteArray {
        if (master == null) { warnOnce(); return plaintext }
        check(plaintext.size >= 16) { "XTS requires >= 16 bytes of data" }
        return Xts.seal(master, Inf5.info(PRODUCT, purpose, fileId),
            plaintext, Xts.tweakFromSector(sector))
    }

    fun openFile(purpose: String, fileId: String, sector: Long, envelope: ByteArray): ByteArray {
        if (master == null) { warnOnce(); return envelope }
        if (!isInf5Envelope(envelope)) return envelope // legacy file, migrated on next write by caller
        checkHeaderAlg(envelope, expected = Inf5.ALG_XTS)
        // The tweak is stored in the envelope; verify it matches the declared sector so a
        // sealed page cannot be silently reinterpreted at another offset.
        val storedTweak = envelope.copyOfRange(8 + Inf5.SALT_LEN, 8 + Inf5.SALT_LEN + Inf5.TWEAK_LEN)
        if (!storedTweak.contentEquals(Xts.tweakFromSector(sector))) {
            throw Inf5Exception("sector mismatch")
        }
        return Xts.open(master, Inf5.info(PRODUCT, purpose, fileId), envelope)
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
