package com.infinitum.ontology.persist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonDepthBoundaryTest {
    private fun nested(n: Int) = "[".repeat(n) + "]".repeat(n)

    @Test
    fun deepestAllowedNestingParsesAndOneMoreIsRejected() {
        var v: Any? = Json.parse(nested(Json.MAX_DEPTH + 1))
        var levels = 0
        while (v is List<*> && v.isNotEmpty()) { v = v[0]; levels++ }
        assertEquals(Json.MAX_DEPTH, levels)
        assertThrows(Json.ParseException::class.java) { Json.parse(nested(Json.MAX_DEPTH + 2)) }
    }

    @Test
    fun deepObjectNestingIsCappedToo() {
        val deep = "{\"a\":".repeat(Json.MAX_DEPTH + 2) + "1" + "}".repeat(Json.MAX_DEPTH + 2)
        assertThrows(Json.ParseException::class.java) { Json.parse(deep) }
    }
}
