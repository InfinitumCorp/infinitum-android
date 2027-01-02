package com.infinitum.ontology.persist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonStructureStrictnessTest {
    private fun bad(text: String) {
        assertThrows(text, Json.ParseException::class.java) { Json.parse(text) }
    }

    @Test
    fun duplicateKeysAreRejectedAtAnyDepth() {
        bad("""{"a":1,"a":2}""")
        bad("""{"x":{"k":1,"k":1}}""")
        bad("""[{"k":1,"k":2}]""")
    }

    @Test
    fun rawControlCharactersInStringsAreRejected() {
        bad("\"a\nb\"")
        bad("\"a\tb\"")
        assertEquals("a\nb", Json.parse("\"a\\nb\""))
    }

    @Test
    fun malformedContainersAreRejected() {
        bad("""{"a":1,}""")
        bad("""[1,]""")
        bad("""{"a" 1}""")
        bad("""{a:1}""")
        bad("""[1 2]""")
        bad("""{"a":1""")
        bad("[1,2")
        bad("\"abc")
        bad("\"\\u12\"")
        bad("\"\\x41\"")
    }

    @Test
    fun trailingDataAndWhitespaceHandling() {
        bad("{} x")
        bad("1 2")
        assertEquals(emptyMap<String, Any?>(), Json.parse("  {  }  "))
        assertEquals(emptyList<Any?>(), Json.parse("\n[ ]\n"))
    }
}
