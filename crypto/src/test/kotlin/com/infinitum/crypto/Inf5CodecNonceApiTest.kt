package com.infinitum.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * A caller-chosen salt and nonce can repeat a GCM (key, nonce) pair, so only this module
 * (test vectors) may supply them; product code gets a fresh random pair on every seal.
 */
class Inf5CodecNonceApiTest {
    @Test
    fun publicSealMethods_takeNoSaltOrNonce() {
        // `internal` functions stay public in bytecode but get a mangled name (seal$module),
        // so an exact name match selects only the API that other modules can call.
        val api = Inf5Codec::class.java.declaredMethods.filter {
            Modifier.isPublic(it.modifiers) && (it.name == "seal" || it.name == "migrateToGcm")
        }
        assertEquals(setOf("seal", "migrateToGcm"), api.map { it.name }.toSet())
        api.forEach { assertEquals("${it.name} parameters", 3, it.parameterCount) }
    }

    @Test
    fun publicSeal_usesFreshSaltAndNonce() {
        Inf5Codec.create { ByteArray(Inf5.MASTER_LEN) { it.toByte() } }.use { codec ->
            val pt = "same input".toByteArray()
            val a = codec.seal("records", "r-1", pt)!!
            val b = codec.seal("records", "r-1", pt)!!
            val saltEnd = Inf5.HEADER_LEN + Inf5.SALT_LEN
            assertFalse(a.copyOfRange(Inf5.HEADER_LEN, saltEnd).contentEquals(b.copyOfRange(Inf5.HEADER_LEN, saltEnd)))
            assertFalse(a.copyOfRange(saltEnd, saltEnd + Inf5.NONCE_LEN)
                .contentEquals(b.copyOfRange(saltEnd, saltEnd + Inf5.NONCE_LEN)))
        }
    }
}
