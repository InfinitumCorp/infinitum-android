package com.infinitum.core.network

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Minimal HTTP response: status code and decoded UTF-8 body. */
data class HttpResponse(val code: Int, val body: String) {
    val isSuccess: Boolean get() = code in 200..299
}

/**
 * Small HTTP surface shared by commercial apps. Keeps networking dependency-free (no OkHttp)
 * so every app stays lean and the fakes in tests are trivial.
 */
interface HttpClient {
    /** POST an application/x-www-form-urlencoded body. */
    suspend fun postForm(url: String, form: Map<String, String>): HttpResponse

    /** GET a URL, optionally with a bearer token. */
    suspend fun get(url: String, bearerToken: String? = null): HttpResponse
}

/** [HttpClient] backed by HttpURLConnection. Runs on Dispatchers.IO. */
class HttpUrlConnectionClient(private val timeoutMillis: Int = 15_000) : HttpClient {

    override suspend fun postForm(url: String, form: Map<String, String>): HttpResponse =
        withContext(Dispatchers.IO) {
            val body = form.entries.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
            open(url).run {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                readResponse(this)
            }
        }

    override suspend fun get(url: String, bearerToken: String?): HttpResponse =
        withContext(Dispatchers.IO) {
            open(url).run {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                if (bearerToken != null) setRequestProperty("Authorization", "Bearer $bearerToken")
                readResponse(this)
            }
        }

    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "Only https endpoints are allowed: $url" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMillis
            readTimeout = timeoutMillis
            instanceFollowRedirects = false
        }
    }

    private fun readResponse(connection: HttpURLConnection): HttpResponse {
        try {
            val code = connection.responseCode
            val stream = if (code in 200..399) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResponse(code, text)
        } catch (e: IOException) {
            return HttpResponse(code = -1, body = e.message ?: "network error")
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
