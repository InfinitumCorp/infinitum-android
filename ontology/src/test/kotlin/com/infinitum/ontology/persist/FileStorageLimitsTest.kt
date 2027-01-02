package com.infinitum.ontology.persist

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class FileStorageLimitsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun oversizeWriteIsRejectedAndLeavesNothingBehind() {
        val dir = tmp.newFolder()
        val s = FileOntologyStorage(dir, maxBytes = 8)
        assertThrows(IOException::class.java) { s.write("a", ByteArray(9)) }
        assertNull(s.read("a"))
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun exactLimitRoundTripsAndOverwriteReplaces() {
        val dir = tmp.newFolder()
        val s = FileOntologyStorage(dir, maxBytes = 8)
        s.write("a", ByteArray(8) { 1 })
        assertArrayEquals(ByteArray(8) { 1 }, s.read("a"))
        s.write("a", byteArrayOf(7))
        assertArrayEquals(byteArrayOf(7), s.read("a"))
        assertEquals(listOf("a.ontology.json"), dir.list()!!.toList())
    }

    @Test
    fun namesAreIndependent() {
        val s = FileOntologyStorage(tmp.newFolder())
        s.write("one", byteArrayOf(1))
        s.write("two", byteArrayOf(2))
        assertArrayEquals(byteArrayOf(1), s.read("one"))
        assertArrayEquals(byteArrayOf(2), s.read("two"))
        assertNull(s.read("three"))
    }
}
