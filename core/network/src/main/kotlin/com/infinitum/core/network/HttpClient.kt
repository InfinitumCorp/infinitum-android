package com.infinitum.core.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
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
class HttpUrlConnectionClient(
    private val timeoutMillis: Int = 15_000,
    /** Larger bodies are refused, so a hostile or broken server cannot exhaust app memory. */
    private val maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES,
) : HttpClient {

    override suspend fun postForm(url: String, form: Map<String, String>): HttpResponse =
        withContext(Dispatchers.IO) {
            val body = form.entries.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
            val connection = try {
                open(url)
            } catch (e: IOException) {
                return@withContext networkError(e)
            }
            connection.run {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
                // Connecting happens on the first write: a DNS, TLS or timeout failure here must
                // come back as code -1 like any other network error, not escape as an exception.
                try {
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                } catch (e: IOException) {
                    disconnect()
                    return@withContext networkError(e)
                }
                readResponse(this)
            }
        }

    override suspend fun get(url: String, bearerToken: String?): HttpResponse =
        withContext(Dispatchers.IO) {
            val connection = try {
                open(url)
            } catch (e: IOException) {
                return@withContext networkError(e)
            }
            connection.run {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                if (bearerToken != null) setRequestProperty("Authorization", "Bearer $bearerToken")
                readResponse(this)
            }
        }

    /** Opens a connection. A malformed URL comes back as an [IOException] (MalformedURLException). */
    private fun open(url: String): HttpURLConnection {
        // The message names the scheme only: a full URL can carry tokens in its query string.
        require(url.startsWith("https://")) { "Only https endpoints are allowed (got ${if (':' in url) url.substringBefore(':') else "no scheme"})" }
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
            val bytes = stream?.use { readCapped(it, maxBodyBytes) } ?: ByteArray(0)
            return HttpResponse(code, String(bytes, Charsets.UTF_8))
        } catch (e: IOException) {
            return networkError(e)
        } finally {
            connection.disconnect()
        }
    }

    private fun networkError(e: IOException): HttpResponse =
        HttpResponse(code = -1, body = e.message ?: "network error")

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        const val DEFAULT_MAX_BODY_BYTES = 2 * 1024 * 1024

        /** Reads [input] fully, or throws [IOException] once more than [maxBytes] arrive. */
        internal fun readCapped(input: InputStream, maxBytes: Int): ByteArray {
            require(maxBytes >= 0) { "maxBytes must not be negative" }
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw IOException("response body larger than $maxBytes bytes")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
