package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Inf5CodecWipeTest {

    @Test
    fun createAndWipe_zeroesProvidedArray_andCodecKeepsTheKey() {
        val original = Inf512MasterProvider.newMaster()
        val handedOver = original.copyOf()

        val env = Inf5Codec.createAndWipe { handedOver }.use { codec ->
            assertArrayEquals(ByteArray(Inf5.MASTER_LEN), handedOver)
            codec.seal("token", "1", "secret".toByteArray())
        }

        // Sealed under the real master, not under the zeroed array.
        Inf5Codec.create { original }.use { codec ->
            assertArrayEquals("secret".toByteArray(), codec.open("token", "1", env))
        }
    }

    @Test
    fun createAndWipe_zeroesRejectedArray() {
        val short = ByteArray(32) { 7 }
        assertThrows(Inf5Exception::class.java) { Inf5Codec.createAndWipe { short } }
        assertArrayEquals(ByteArray(32), short)
    }

    @Test
    fun createAndWipe_withoutMaster_isPlaintextFallback() {
        Inf5Codec.createAndWipe { null }.use { codec ->
            assertFalse(codec.enabled)
            assertTrue(codec.seal("token", "1", byteArrayOf(1))!!.contentEquals(byteArrayOf(1)))
        }
    }

    @Test
    fun createEncryptedAndWipe_withoutMaster_throws() {
        val error = assertThrows(Inf5Exception::class.java) { Inf5Codec.createEncryptedAndWipe { null } }
        assertEquals("no master key", error.message)
    }

    @Test
    fun createEncryptedAndWipe_withMaster_encryptsAndZeroesProvidedArray() {
        val handedOver = Inf512MasterProvider.newMaster()

        Inf5Codec.createEncryptedAndWipe { handedOver }.use { codec ->
            assertArrayEquals(ByteArray(Inf5.MASTER_LEN), handedOver)
            assertTrue(codec.enabled)
            val env = codec.seal("token", "1", "secret".toByteArray())!!
            assertFalse(env.contentEquals("secret".toByteArray()))
            assertArrayEquals("secret".toByteArray(), codec.open("token", "1", env))
        }
    }

    @Test
    fun createEncryptedAndWipe_zeroesRejectedArray() {
        val short = ByteArray(32) { 7 }
        assertThrows(Inf5Exception::class.java) { Inf5Codec.createEncryptedAndWipe { short } }
        assertArrayEquals(ByteArray(32), short)
    }
}
