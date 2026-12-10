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

    @Test
    fun postToUnreachableHostIsANetworkErrorNotAnException() {
        // Port 1 on loopback refuses at once; the failure happens while writing the form body.
        val response = kotlinx.coroutines.runBlocking {
            HttpUrlConnectionClient(timeoutMillis = 2_000).postForm("https://127.0.0.1:1/token", mapOf("a" to "b"))
        }
        assertEquals(-1, response.code)
    }

    @Test
    fun getFromUnreachableHostIsANetworkError() {
        val response = kotlinx.coroutines.runBlocking {
            HttpUrlConnectionClient(timeoutMillis = 2_000).get("https://127.0.0.1:1/")
        }
        assertEquals(-1, response.code)
    }

    @Test
    fun refusalMessageNeverEchoesTheUrlQuery() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { HttpUrlConnectionClient().get("http://example.org/cb?code=SECRET123") }
        }
        assertEquals(false, e.message.orEmpty().contains("SECRET123"))
    }

    @Test
    fun malformedHttpsUrlIsANetworkErrorNotAnException() {
        val get = kotlinx.coroutines.runBlocking { HttpUrlConnectionClient().get("https://host:notaport/") }
        val post = kotlinx.coroutines.runBlocking {
            HttpUrlConnectionClient().postForm("https://host:notaport/", mapOf("a" to "b"))
        }
        assertEquals(-1, get.code)
        assertEquals(-1, post.code)
    }
}
