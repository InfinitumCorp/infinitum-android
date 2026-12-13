package com.infinitum.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Inf5InfoTest {
    private val master = ByteArray(Inf5.MASTER_LEN) { it.toByte() }

    @Test fun info_buildsCanonicalString() {
        assertEquals("inf512-v1|p|records|r-1", Inf5.info("p", "records", "r-1"))
    }

    @Test fun info_pipeInAnyField_throwsInf5Exception() {
        assertThrows(Inf5Exception::class.java) { Inf5.info("a|b", "records", "r") }
        assertThrows(Inf5Exception::class.java) { Inf5.info("p", "rec|ords", "r") }
        assertThrows(Inf5Exception::class.java) { Inf5.info("p", "records", "r|1") }
    }

    @Test fun codecSeal_pipeInRecordId_throwsInf5Exception() {
        val codec = Inf5Codec.create { master }
        assertThrows(Inf5Exception::class.java) { codec.seal("records", "r|1", "x".toByteArray()) }
    }

    @Test fun codecOpen_pipeInRecordId_throwsInf5Exception() {
        val codec = Inf5Codec.create { master }
        val env = codec.seal("records", "r-1", "x".toByteArray())
        assertThrows(Inf5Exception::class.java) { codec.open("records", "r|1", env!!) }
    }
}
