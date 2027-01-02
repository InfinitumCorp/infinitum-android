package com.infinitum.ontology.persist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonNumberAndSurrogateTest {
    @Test
    fun loneSurrogatesAndEscapedSurrogatePairsRoundTrip() {
        val lone = "a\uD800b\uDC00c"
        assertEquals(lone, Json.parse(Json.write(lone)))
        assertEquals("😀", Json.parse("\"\\ud83d\\ude00\""))
        assertEquals("\u001f", Json.parse(Json.write("\u001f")))
        assertTrue(Json.write("\u001f").contains("\\u001f"))
    }

    @Test
    fun numberEdgeCases() {
        assertEquals(0L, Json.parse("-0"))
        assertEquals(Long.MAX_VALUE, Json.parse("9223372036854775807"))
        assertEquals(Long.MIN_VALUE, Json.parse("-9223372036854775808"))
        assertEquals(1.0, Json.parse("1.0"))
        assertEquals(100.0, Json.parse("1E2"))
        assertEquals(1.5f.toDouble(), Json.parse(Json.write(1.5f)))
        assertEquals(Json.parse("3.0E10"), Json.parse(Json.write(3.0e10)))
        assertThrows(IllegalArgumentException::class.java) { Json.write(Float.POSITIVE_INFINITY) }
        assertThrows(IllegalArgumentException::class.java) { Json.write(Double.NEGATIVE_INFINITY) }
        for (bad in listOf("+1", ".5", "1.e2", "--1", "0x10", "1e+", "Infinity", "NaN")) {
            assertThrows("input: $bad", Json.ParseException::class.java) { Json.parse(bad) }
        }
    }
}
