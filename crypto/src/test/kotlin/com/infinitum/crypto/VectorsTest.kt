package com.infinitum.crypto

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest

/**
 * Known-answer tests against the FROZEN cross-language vectors
 * (vectors vendored byte-identical from InfinitumCorp/infinitum-crypto @ 6d7b775).
 * The envelope bytes are the contract; any drift here is a release blocker.
 */
class VectorsTest {
    private val v = JSONObject(
        VectorsTest::class.java.classLoader
            .getResourceAsStream("inf512/inf512-v1.json")!!.readBytes().decodeToString(),
    )

    private fun h(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun x(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** Regenerating the vectors to match a changed format must not pass unnoticed. */
    @Test fun vectorsFile_isTheUpstreamCopy() {
        val bytes = VectorsTest::class.java.classLoader
            .getResourceAsStream("inf512/inf512-v1.json")!!.readBytes()
        // Ignore CR so a Windows autocrlf checkout does not count as drift.
        val lf = bytes.filter { it != '\r'.code.toByte() }.toByteArray()
        assertEquals(
            "531e03b911037a6dd62d2ae6d2a071d21b9bfe537c608caa0c836952503a8d10",
            x(MessageDigest.getInstance("SHA-256").digest(lf)),
        )
    }

    @Test fun sha512_vector() {
        val s = v.getJSONArray("sha512").getJSONObject(0)
        assertEquals(s.getString("digest"), x(Inf5.sha512(h(s.getString("input")))))
    }

    @Test fun hmacSha512_vector() {
        val m = v.getJSONArray("hmacSha512").getJSONObject(0)
        assertEquals(m.getString("mac"), x(Inf5.hmacSha512(h(m.getString("key")), h(m.getString("data")))))
    }

    @Test fun hkdfSha512_vectors() {
        val a = v.getJSONArray("hkdfSha512")
        for (i in 0 until a.length()) {
            val k = a.getJSONObject(i)
            assertEquals(
                k.getString("okm"),
                x(Inf5.hkdfSha512(h(k.getString("master")), h(k.getString("salt")), k.getString("info"), k.getInt("length"))),
            )
        }
    }

    @Test fun gcm_knownAnswer_roundTrip_and_tamper() {
        val a = v.getJSONArray("gcm")
        for (i in 0 until a.length()) {
            val k = a.getJSONObject(i)
            val master = h(k.getString("master")); val info = k.getString("info"); val pt = h(k.getString("plaintext"))
            // Deterministic seal must reproduce the frozen envelope byte-for-byte.
            val env = Inf5.sealGcm(master, info, pt, h(k.getString("salt")), h(k.getString("nonce")))
            assertEquals(k.getString("envelope"), x(env))
            // Round-trip.
            assertArrayEquals(pt, Inf5.openGcm(master, info, env))
            // Tamper: flip one ciphertext-area bit -> authentication must fail.
            for (pos in intArrayOf(env.size - 1, 60)) {
                if (pos < 52) continue
                val bad = env.copyOf(); bad[pos] = (bad[pos].toInt() xor 1).toByte()
                try {
                    Inf5.openGcm(master, info, bad)
                    fail("tampered envelope at $pos accepted")
                } catch (_: Inf5Exception) { /* expected */ }
            }
        }
    }

    @Test fun xtsRaw_knownAnswer() {
        val r = v.getJSONArray("xtsRaw").getJSONObject(0)
        assertEquals(
            r.getString("ciphertext"),
            x(Xts.crypt(h(r.getString("key")), h(r.getString("tweak")), h(r.getString("plaintext")), true)),
        )
        // And the inverse direction decrypts back.
        assertArrayEquals(
            h(r.getString("plaintext")),
            Xts.crypt(h(r.getString("key")), h(r.getString("tweak")), h(r.getString("ciphertext")), false),
        )
    }

    @Test fun xtsEnvelope_knownAnswer_roundTrip_and_tamper() {
        val a = v.getJSONArray("xtsEnvelope")
        for (i in 0 until a.length()) {
            val k = a.getJSONObject(i)
            val master = h(k.getString("master")); val info = k.getString("info"); val pt = h(k.getString("plaintext"))
            val env = Xts.seal(master, info, pt, h(k.getString("tweak")), h(k.getString("salt")))
            assertEquals(k.getString("envelope"), x(env))
            assertArrayEquals(pt, Xts.open(master, info, env))
            val bad = env.copyOf(); bad[env.size - 1] = (bad[env.size - 1].toInt() xor 1).toByte()
            try {
                Xts.open(master, info, bad)
                fail("tampered XTS envelope accepted")
            } catch (_: Inf5Exception) { /* expected */ }
        }
    }

    @Test fun negative_xtsEqualHalves_rejected() {
        val key = h(v.getJSONObject("negative").getString("xtsEqualHalvesKey"))
        try {
            Xts.crypt(key, ByteArray(16), ByteArray(32), true)
            fail("equal halves accepted")
        } catch (_: Inf5Exception) { /* expected */ }
    }
}
