package com.infinitum.core.persist

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SnapshotJsonTest {

    @Test
    fun missingOrNullIsNull() {
        val o = JSONObject("""{"a":null}""")
        assertNull(o.optionalString("a"))
        assertNull(o.optionalString("b"))
        assertNull(o.optionalInt("a"))
        assertNull(o.optionalInt("b"))
    }

    @Test
    fun valuesOfTheRightTypeAreRead() {
        val o = JSONObject("""{"s":"null","i":42,"d":7.0}""")
        assertEquals("null", o.optionalString("s"))
        assertEquals(42, o.optionalInt("i"))
        assertEquals(7, o.optionalInt("d"))
    }

    @Test
    fun wrongTypesThrow() {
        val o = JSONObject("""{"n":5,"b":true,"s":"5","f":1.5,"big":3000000000,"arr":[]}""")
        listOf("n", "b", "arr").forEach { k ->
            assertThrows(k, IllegalArgumentException::class.java) { o.optionalString(k) }
        }
        listOf("s", "f", "big", "b", "arr").forEach { k ->
            assertThrows(k, IllegalArgumentException::class.java) { o.optionalInt(k) }
        }
    }
}
