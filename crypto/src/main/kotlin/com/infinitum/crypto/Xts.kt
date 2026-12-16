package com.infinitum.crypto

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-XTS (IEEE 1619) over the platform AES block cipher.
 * Neither stock JCE nor Tink ships XTS, so this composes the standard mode from
 * single-block AES (vetted primitive). Validated against vectors/inf512-v1.json
 * (which are produced by OpenSSL via Node). XTS is NOT authenticated: Inf5.sealXts adds HMAC-SHA-512.
 */
object Xts {
    /**
     * IEEE 1619-2018 / NIST SP 800-38E: one XTS data unit is at most 2^20 AES blocks (16 MiB).
     * OpenSSL 3 (behind the TypeScript reference) refuses longer units, so anything larger
     * sealed here could never be opened cross-platform. Callers split files into pages/sectors.
     */
    const val MAX_DATA_UNIT = (1 shl 20) * 16

    /** Bytes handed to the block cipher per call for full blocks; a multiple of the block size. */
    private const val CHUNK = 4096

    private fun aes(key: ByteArray, enc: Boolean) = Cipher.getInstance("AES/ECB/NoPadding").apply {
        init(if (enc) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
    }

    /** Multiplies [t] by the primitive element in place, so no earlier tweak is left on the heap. */
    private fun mulAlpha(t: ByteArray) {
        var carry = 0
        for (i in 0 until 16) { val b = t[i].toInt() and 0xff; t[i] = ((b shl 1) or carry).toByte(); carry = b ushr 7 }
        if (carry != 0) t[0] = (t[0].toInt() xor 0x87).toByte()
    }
    private fun xor(a: ByteArray, b: ByteArray, off: Int = 0) = ByteArray(16) { (a[off + it].toInt() xor b[it].toInt()).toByte() }

    fun crypt(key: ByteArray, tweak: ByteArray, data: ByteArray, enc: Boolean): ByteArray {
        if (key.size != 64) throw Inf5Exception("XTS key must be 64 bytes")
        if (tweak.size != 16 || data.size < 16) throw Inf5Exception("bad tweak/data length")
        if (data.size > MAX_DATA_UNIT) throw Inf5Exception("XTS data unit exceeds $MAX_DATA_UNIT bytes; split into sectors")
        val k1 = key.copyOfRange(0, 32); val k2 = key.copyOfRange(32, 64)
        val c1: Cipher
        val t: ByteArray
        try {
            // Compared as the slices wiped below: throwaway copies would stay on the heap.
            if (MessageDigest.isEqual(k1, k2)) throw Inf5Exception("XTS key halves are equal")
            c1 = aes(k1, enc)
            t = aes(k2, true).doFinal(tweak)
        } finally {
            k1.fill(0); k2.fill(0) // SecretKeySpec keeps its own clone; wipe the halves we sliced
        }
        fun blk(src: ByteArray, off: Int, tw: ByteArray): ByteArray {
            val masked = xor(src, tw, off)
            val result = c1.doFinal(masked)
            return xor(result, tw).also { masked.fill(0); result.fill(0) }
        }
        val out = ByteArray(data.size)
        val full = data.size / 16; val rem = data.size % 16
        val plain = if (rem == 0) full else full - 1
        // Full blocks go through the cipher a chunk at a time: one call per block is slow
        // (on Android each call crosses into native code).
        val bulk = plain * 16
        val tweaks = ByteArray(minOf(CHUNK, bulk))
        val masked = ByteArray(tweaks.size)
        var pos = 0
        while (pos < bulk) {
            val n = minOf(CHUNK, bulk - pos)
            for (off in 0 until n step 16) { t.copyInto(tweaks, off); mulAlpha(t) }
            for (i in 0 until n) masked[i] = (data[pos + i].toInt() xor tweaks[i].toInt()).toByte()
            val result = c1.doFinal(masked, 0, n)
            for (i in 0 until n) out[pos + i] = (result[i].toInt() xor tweaks[i].toInt()).toByte()
            result.fill(0)
            pos += n
        }
        tweaks.fill(0); masked.fill(0) // both would give away data or the tweak stream
        if (rem == 0) {
            t.fill(0)
            return out
        }
        val tNext = t.copyOf().also { mulAlpha(it) }; val o = plain * 16
        if (enc) {
            val cc = blk(data, o, t)
            val pp = data.copyOfRange(o + 16, data.size) + cc.copyOfRange(rem, 16)
            blk(pp, 0, tNext).copyInto(out, o); cc.copyInto(out, o + 16, 0, rem)
            pp.fill(0); cc.fill(0)
        } else {
            val pp = blk(data, o, tNext)
            val cc = data.copyOfRange(o + 16, data.size) + pp.copyOfRange(rem, 16)
            blk(cc, 0, t).copyInto(out, o); pp.copyInto(out, o + 16, 0, rem)
            pp.fill(0); cc.fill(0)
        }
        t.fill(0); tNext.fill(0)
        return out
    }

    fun tweakFromSector(sector: Long): ByteArray {
        val t = ByteArray(16); var s = sector
        for (i in 0 until 8) { t[i] = (s and 0xff).toByte(); s = s ushr 8 }
        return t
    }

    fun seal(master: ByteArray, info: String, pt: ByteArray, tweak: ByteArray,
             salt: ByteArray = ByteArray(Inf5.SALT_LEN).also { java.security.SecureRandom().nextBytes(it) }): ByteArray {
        if (master.size != Inf5.MASTER_LEN) throw Inf5Exception("master must be 64 bytes")
        // open() reads a fixed 32-byte salt and 16-byte tweak; reject anything else up front
        // so we never write an envelope that cannot be opened.
        if (salt.size != Inf5.SALT_LEN) throw Inf5Exception("salt must be ${Inf5.SALT_LEN} bytes")
        if (tweak.size != Inf5.TWEAK_LEN) throw Inf5Exception("tweak must be ${Inf5.TWEAK_LEN} bytes")
        val okm = Inf5.hkdfSha512(master, salt, info, 128)
        val encKey = okm.copyOfRange(0, 64); val macKey = okm.copyOfRange(64, 128)
        try {
            val body = Inf5.header(Inf5.ALG_XTS) + salt + tweak + crypt(encKey, tweak, pt, true)
            return body + Inf5.hmacSha512(macKey, body + info.toByteArray(Charsets.UTF_8))
        } finally {
            okm.fill(0); encKey.fill(0); macKey.fill(0)
        }
    }

    fun open(master: ByteArray, info: String, env: ByteArray): ByteArray {
        if (master.size != Inf5.MASTER_LEN) throw Inf5Exception("master must be 64 bytes")
        if (env.size < 8 + 32 + 16 + 16 + 64 || env[5].toInt() != Inf5.ALG_XTS || env[4].toInt() != 1 || env[6].toInt() != 1 || env[7].toInt() != 0 ||
            !env.copyOfRange(0, 4).contentEquals(byteArrayOf(0x49, 0x4e, 0x46, 0x35))) throw Inf5Exception("bad envelope")
        val okm = Inf5.hkdfSha512(master, env.copyOfRange(8, 40), info, 128)
        val encKey = okm.copyOfRange(0, 64); val macKey = okm.copyOfRange(64, 128)
        try {
            val body = env.copyOfRange(0, env.size - 64)
            val want = Inf5.hmacSha512(macKey, body + info.toByteArray(Charsets.UTF_8))
            if (!MessageDigest.isEqual(want, env.copyOfRange(env.size - 64, env.size))) throw Inf5Exception("authentication failed")
            return crypt(encKey, body.copyOfRange(40, 56), body.copyOfRange(56, body.size), false)
        } finally {
            okm.fill(0); encKey.fill(0); macKey.fill(0)
        }
    }
}
