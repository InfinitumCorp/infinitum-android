package com.infinitum.core.network

import java.io.IOException
import kotlinx.coroutines.delay

/**
 * Retry rules for transient HTTP failures: exponential backoff with a cap and a bounded attempt count.
 *
 * Pure Kotlin. Nothing is wired into [HttpUrlConnectionClient] yet, so existing behavior is unchanged.
 * Only retry requests that are safe to repeat (GET, or a POST the server treats as idempotent).
 * Retrying a form POST can submit it twice.
 */
data class RetryPolicy(
    /** Total tries including the first one. */
    val maxAttempts: Int = 3,
    /** Delay before the first retry. */
    val initialDelayMillis: Long = 500L,
    /** Upper bound for any single delay, including server-requested delays. */
    val maxDelayMillis: Long = 8_000L,
    /** Growth factor between consecutive retry delays. */
    val multiplier: Double = 2.0,
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
        require(initialDelayMillis >= 0L) { "initialDelayMillis must not be negative" }
        require(maxDelayMillis >= initialDelayMillis) { "maxDelayMillis must be at least initialDelayMillis" }
        require(multiplier >= 1.0) { "multiplier must be at least 1.0" }
    }

    /**
     * True when another try should be made after [attemptsMade] tries (1-based) that ended with [code].
     * Use [NETWORK_ERROR] as the code for a connection failure with no HTTP status.
     */
    fun shouldRetry(attemptsMade: Int, code: Int): Boolean =
        attemptsMade in 1 until maxAttempts && isRetryableCode(code)

    /**
     * Delay before retry number [retryNumber] (1 = the wait before the second try).
     * Grows by [multiplier] each time and never exceeds [maxDelayMillis].
     */
    fun delayMillis(retryNumber: Int): Long {
        require(retryNumber >= 1) { "retryNumber starts at 1" }
        var delay = initialDelayMillis.toDouble()
        var step = 1
        while (step < retryNumber && delay < maxDelayMillis) {
            delay *= multiplier
            step++
        }
        return minOf(delay, maxDelayMillis.toDouble()).toLong()
    }

    /**
     * Runs [block] until it returns a non-retryable response or attempts run out, then returns the last response.
     * A thrown [IOException] counts as a [NETWORK_ERROR] try. [pause] does the waiting and defaults to a coroutine delay.
     */
    suspend fun execute(
        block: suspend () -> HttpResponse,
        pause: suspend (Long) -> Unit = { delay(it) },
    ): HttpResponse {
        var attempt = 1
        while (true) {
            val response = try {
                block()
            } catch (e: IOException) {
                HttpResponse(NETWORK_ERROR, e.message ?: "network error")
            }
            if (!shouldRetry(attempt, response.code)) return response
            pause(delayMillis(attempt))
            attempt++
        }
    }

    companion object {
        /** Code used for a connection failure that produced no HTTP status (matches [HttpUrlConnectionClient]). */
        const val NETWORK_ERROR = -1

        /** Parses a Retry-After header given in whole seconds. Returns null for dates, blanks, negatives or garbage. */
        fun parseRetryAfterMillis(headerValue: String?): Long? {
            val seconds = headerValue?.trim()?.toLongOrNull() ?: return null
            if (seconds < 0L) return null
            return if (seconds > Long.MAX_VALUE / 1_000L) Long.MAX_VALUE else seconds * 1_000L
        }

        /**
         * Codes worth another try: connection failure, request timeout, too early, too many requests,
         * and the usual transient server errors. 501 (not implemented) and other 5xx are not retried.
         */
        fun isRetryableCode(code: Int): Boolean = when (code) {
            NETWORK_ERROR, 408, 425, 429, 500, 502, 503, 504 -> true
            else -> false
        }
    }
}
