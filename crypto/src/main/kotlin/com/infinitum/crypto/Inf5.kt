package com.infinitum.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** inf512-v1 reference (JVM/Android). Byte layout is identical to the TypeScript package; see vectors/. */
class Inf5Exception(msg: String) : Exception(msg)

object Inf5 {
    const val FORMAT_ID = "inf512-v1"
    private val MAGIC = byteArrayOf(0x49, 0x4e, 0x46, 0x35)
    const val ALG_GCM = 1
    const val ALG_XTS = 2
    const val HEADER_LEN = 8
    const val SALT_LEN = 32
    const val NONCE_LEN = 12
    const val TAG_LEN = 16
    const val TWEAK_LEN = 16
    /** RFC 5869 output cap for HKDF-SHA-512: 255 * 64. */
    const val HKDF_MAX_LEN = 255 * 64
    const val MAC_LEN = 64
    const val MASTER_LEN = 64
    private val rng = SecureRandom()

    fun header(alg: Int) = MAGIC + byteArrayOf(1, alg.toByte(), 1, 0)

    fun info(product: String, purpose: String, id: String): String {
        // '|' separates the fields; allowing it would let ("a|b","c") and ("a","b|c") share a key.
        // Throw Inf5Exception (not IllegalArgumentException) so codec callers catch one error type.
        if (listOf(product, purpose, id).any { it.contains('|') }) throw Inf5Exception("'|' not allowed in info fields")
        return "$FORMAT_ID|$product|$purpose|$id"
    }

    private fun checkHeader(env: ByteArray, alg: Int) {
        if (env.size < HEADER_LEN || !env.copyOfRange(0, 4).contentEquals(MAGIC)) throw Inf5Exception("bad magic")
        if (env[4].toInt() != 1 || env[6].toInt() != 1 || env[7].toInt() != 0) throw Inf5Exception("unsupported")
        if (env[5].toInt() != alg) throw Inf5Exception("wrong algorithm")
    }

    fun hmacSha512(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA512").apply { init(SecretKeySpec(key, "HmacSHA512")) }.doFinal(data)

    fun sha512(d: ByteArray): ByteArray = MessageDigest.getInstance("SHA-512").digest(d)

    /** HKDF-SHA-512 (RFC 5869) built on the platform HMAC. */
    fun hkdfSha512(ikm: ByteArray, salt: ByteArray, info: String, len: Int): ByteArray {
        // RFC 5869: L <= 255*HashLen. Past that the one-byte counter wraps to 0 and the
        // output silently stops being HKDF, so refuse instead.
        if (len < 0 || len > HKDF_MAX_LEN) throw Inf5Exception("HKDF length must be 0..$HKDF_MAX_LEN")
        // RFC 5869: an absent salt means HashLen zero bytes (SecretKeySpec rejects an empty key).
        val prk = hmacSha512(if (salt.isEmpty()) ByteArray(64) else salt, ikm)
        val infoBytes = info.toByteArray(Charsets.UTF_8)
        // Fill a plain array (not a ByteArrayOutputStream, whose internal buffer cannot be
        // wiped) and zero the PRK and every intermediate T(i) before returning.
        val out = ByteArray(len)
        var t = ByteArray(0)
        try {
            var pos = 0
            var i = 1
            while (pos < len) {
                // Built in one array: concatenating would leave an unwiped copy of T(i-1),
                // which is key material, in the temporary.
                val input = ByteArray(t.size + infoBytes.size + 1)
                t.copyInto(input)
                infoBytes.copyInto(input, t.size)
                input[input.size - 1] = i.toByte()
                val next = hmacSha512(prk, input)
                input.fill(0); t.fill(0); t = next
                val n = minOf(t.size, len - pos)
                t.copyInto(out, pos, 0, n)
                pos += n; i++
            }
            return out
        } finally {
            prk.fill(0); t.fill(0)
        }
    }

    fun randomMaster() = ByteArray(MASTER_LEN).also { rng.nextBytes(it) }
    private fun checkMaster(m: ByteArray) { if (m.size != MASTER_LEN) throw Inf5Exception("master must be 64 bytes") }

    fun sealGcm(master: ByteArray, info: String, pt: ByteArray,
                salt: ByteArray = ByteArray(SALT_LEN).also { rng.nextBytes(it) },
                nonce: ByteArray = ByteArray(NONCE_LEN).also { rng.nextBytes(it) }): ByteArray {
        checkMaster(master)
        // openGcm reads a fixed 32-byte salt and 12-byte nonce; any other length would
        // seal fine (JCE GCM takes any IV size) but produce an envelope that can never be opened.
        if (salt.size != SALT_LEN) throw Inf5Exception("salt must be $SALT_LEN bytes")
        if (nonce.size != NONCE_LEN) throw Inf5Exception("nonce must be $NONCE_LEN bytes")
        val h = header(ALG_GCM)
        val key = hkdfSha512(master, salt, info, 32)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(h + info.toByteArray(Charsets.UTF_8))
            return h + salt + nonce + c.doFinal(pt) // JCE appends the tag
        } finally {
            key.fill(0) // SecretKeySpec cloned it; wipe our copy of the derived key
        }
    }

    fun openGcm(master: ByteArray, info: String, env: ByteArray): ByteArray {
        checkMaster(master); checkHeader(env, ALG_GCM)
        if (env.size < HEADER_LEN + SALT_LEN + NONCE_LEN + TAG_LEN) throw Inf5Exception("short")
        val salt = env.copyOfRange(8, 40); val nonce = env.copyOfRange(40, 52)
        val key = hkdfSha512(master, salt, info, 32)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(env.copyOfRange(0, HEADER_LEN) + info.toByteArray(Charsets.UTF_8))
            try { return c.doFinal(env, 52, env.size - 52) } catch (e: Exception) { throw Inf5Exception("authentication failed") }
        } finally {
            key.fill(0)
        }
    }
}
