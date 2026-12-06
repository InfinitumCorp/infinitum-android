package com.infinitum.core.network

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HttpClientTest {

    @Test
    fun isSuccessOnlyFor2xx() {
        assertTrue(HttpResponse(200, "").isSuccess)
        assertTrue(HttpResponse(204, "").isSuccess)
        assertTrue(HttpResponse(299, "").isSuccess)
        assertFalse(HttpResponse(199, "").isSuccess)
        assertFalse(HttpResponse(301, "").isSuccess)
        assertFalse(HttpResponse(404, "").isSuccess)
        assertFalse(HttpResponse(-1, "network error").isSuccess)
    }

    @Test
    fun getRejectsNonHttpsUrls() = runTest {
        val client = HttpUrlConnectionClient()
        try {
            client.get("http://example.com/")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("https"))
        }
    }

    @Test
    fun postFormRejectsNonHttpsUrls() = runTest {
        val client = HttpUrlConnectionClient()
        try {
            client.postForm("ftp://example.com/", mapOf("a" to "b"))
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals(true, e.message!!.startsWith("Only https"))
        }
    }
}
