package com.infinitum.core.network

import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HttpClientTest {

    @Test
    fun bodyAtTheCapIsReadFully() {
        val body = ByteArray(20_000) { (it % 251).toByte() }
        assertArrayEquals(body, HttpUrlConnectionClient.readCapped(ByteArrayInputStream(body), 20_000))
    }

    @Test
    fun bodyOverTheCapIsRefused() {
        assertThrows(IOException::class.java) {
            HttpUrlConnectionClient.readCapped(ByteArrayInputStream(ByteArray(20_001)), 20_000)
        }
    }

    @Test
    fun emptyBodyIsEmpty() {
        assertEquals(0, HttpUrlConnectionClient.readCapped(ByteArrayInputStream(ByteArray(0)), 10).size)
    }

    @Test
    fun plainHttpIsRefusedBeforeAnyConnection() {
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { HttpUrlConnectionClient().get("http://example.org/") }
        }
    }
}
