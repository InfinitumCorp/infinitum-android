package com.infinitum.ontology.persist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonTest {
    @Test
    fun roundTripsValuesAndEscapes() {
        val v = linkedMapOf(
            "s" to "a\"b\\c\n\t\u0000\u2028é😀", "n" to null, "t" to true, "f" to false,
            "l" to Long.MIN_VALUE, "d" to -1.25e-7, "list" to listOf(1L, listOf<Any?>(), mapOf<String, Any?>()),
        )
        assertEquals(v, Json.parse(Json.write(v)))
        assertEquals(mapOf("a" to listOf(1L, 2.5, "x")), Json.parse(" { \"a\" : [ 1 , 2.5 , \"\\u0078\" ] } "))
        assertEquals(1.0e300, Json.parse("1e300"))
        assertEquals(9.223372036854775808E18, Json.parse("9223372036854775808")) // beyond Long: Double
    }

    @Test
    fun rejectsMalformedInput() {
        for (bad in listOf(
            "", "{", "[1,]", "{\"a\":1,}", "{\"a\" 1}", "01", "-", "1.", "1e", "tru", "\"\\x\"", "\"\u0001\"",
            "\"abc", "\"\\u+041\"", "\"\\u-001\"", "\"\\u00g1\"", "{\"a\":1,\"a\":2}", "1 2", "1e400", "[".repeat(Json.MAX_DEPTH + 2) + "]".repeat(Json.MAX_DEPTH + 2),
        )) {
            assertThrows("input: $bad", Json.ParseException::class.java) { Json.parse(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { Json.write(Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { Json.write(Any()) }
    }

    @Test
    fun writeRejectsNonStringMapKeysWithIllegalArgument() {
        assertThrows(IllegalArgumentException::class.java) { Json.write(mapOf(1 to "x")) }
        assertThrows(IllegalArgumentException::class.java) { Json.write(mapOf<Any?, Any?>(null to "x")) }
    }

    @Test
    fun writeRejectsCyclicStructuresInsteadOfOverflowingStack() {
        val cyclic = arrayListOf<Any?>()
        cyclic.add(cyclic)
        assertThrows(IllegalArgumentException::class.java) { Json.write(cyclic) }
        var ok: Any? = 1L
        repeat(Json.MAX_DEPTH) { ok = listOf(ok) }
        assertEquals(ok, Json.parse(Json.write(ok)))
    }

    @Test
    fun writesShortByteAndFloatNumbers() {
        assertEquals("[3,-4,1.5]", Json.write(listOf(3.toShort(), (-4).toByte(), 1.5f)))
        assertEquals("0.1", Json.write(0.1f))
        assertThrows(IllegalArgumentException::class.java) { Json.write(Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { Json.write(Float.POSITIVE_INFINITY) }
    }

    @Test
    fun parsesSurrogateEscapesAndNumberEdgeCases() {
        assertEquals("\uD83D\uDE00", Json.parse("\"\\ud83d\\uDE00\""))
        assertEquals("\uD800", Json.parse(Json.write("\uD800"))) // lone surrogate survives a round trip
        assertEquals(0L, Json.parse("-0"))
        assertEquals(Long.MAX_VALUE, Json.parse("9223372036854775807"))
        assertEquals(-2.5e-3, Json.parse("-2.5E-3"))
        val atLimit = "[".repeat(Json.MAX_DEPTH + 1) + "]".repeat(Json.MAX_DEPTH + 1)
        Json.parse(atLimit)
        assertThrows(Json.ParseException::class.java) { Json.parse("[" + atLimit + "]") }
    }
}
