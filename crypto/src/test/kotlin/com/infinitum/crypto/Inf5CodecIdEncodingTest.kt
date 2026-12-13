package com.infinitum.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UTF-8 has no encoding for an unpaired surrogate and the JVM substitutes '?', so without a
 * check distinct purposes/ids would derive the same key and open each other's envelopes.
 */
class Inf5CodecIdEncodingTest {
    private val data = "0123456789abcdef-payload".toByteArray()
    private fun codec() = Inf5Codec.create { ByteArray(Inf5.MASTER_LEN) { it.toByte() } }

    // Lone high, lone low, high at the end of the string, and a reversed pair.
    private val malformed = listOf("a\uD800b", "a\uDC00b", "a\uD800", "\uDC00\uD800")

    private fun rejected(block: () -> Unit) {
        val e = runCatching(block).exceptionOrNull()
        assertEquals(Inf5Exception::class.java, e?.javaClass)
    }

    @Test
    fun unpairedSurrogate_cannotOpenTheQuestionMarkRecord() {
        codec().use { c ->
            val env = c.seal("p", "user-?", data)
            rejected { c.open("p", "user-\uD800", env) }
            val file = c.sealFile("p", "file-?", 0, data)
            rejected { c.openFile("p", "file-\uD800", 0, file) }
        }
    }

    @Test
    fun unpairedSurrogate_isRejectedInPurposeAndIdOnEveryPath() {
        codec().use { c ->
            val env = c.seal("p", "id", data)
            val file = c.sealFile("p", "id", 0, data)
            for (bad in malformed) {
                rejected { c.seal(bad, "id", data) }
                rejected { c.seal("p", bad, data) }
                rejected { c.migrateToGcm("p", bad, data) }
                rejected { c.open(bad, "id", env) }
                rejected { c.open("p", bad, env) }
                rejected { c.sealFile("p", bad, 0, data) }
                rejected { c.openFile(bad, "id", 0, file) }
            }
        }
    }

    @Test
    fun pairedSurrogatesAndNonAsciiIds_stillRoundTrip() {
        codec().use { c ->
            val id = "запись-🔒"
            assertArrayEquals(data, c.open("p", id, c.seal("p", id, data)))
            assertArrayEquals(data, c.openFile("p", id, 3, c.sealFile("p", id, 3, data)))
        }
    }
}
