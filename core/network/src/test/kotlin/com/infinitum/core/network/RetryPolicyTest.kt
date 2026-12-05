package com.infinitum.core.network

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {

    private val policy = RetryPolicy(maxAttempts = 4, initialDelayMillis = 500L, maxDelayMillis = 3_000L, multiplier = 2.0)

    @Test
    fun delaysGrowExponentiallyAndAreCapped() {
        assertEquals(500L, policy.delayMillis(1))
        assertEquals(1_000L, policy.delayMillis(2))
        assertEquals(2_000L, policy.delayMillis(3))
        assertEquals(3_000L, policy.delayMillis(4))
        assertEquals(3_000L, policy.delayMillis(50))
    }

    @Test
    fun zeroInitialDelayStaysZero() {
        val p = RetryPolicy(initialDelayMillis = 0L, maxDelayMillis = 0L)
        assertEquals(0L, p.delayMillis(1))
        assertEquals(0L, p.delayMillis(10))
    }

    @Test(expected = IllegalArgumentException::class)
    fun retryNumberMustStartAtOne() {
        policy.delayMillis(0)
    }

    @Test
    fun retryableCodesAreTransientOnly() {
        listOf(-1, 408, 425, 429, 500, 502, 503, 504).forEach {
            assertTrue("code $it should retry", RetryPolicy.isRetryableCode(it))
        }
        listOf(200, 201, 301, 400, 401, 403, 404, 409, 501, 505).forEach {
            assertFalse("code $it should not retry", RetryPolicy.isRetryableCode(it))
        }
    }

    @Test
    fun shouldRetryStopsAtMaxAttempts() {
        assertTrue(policy.shouldRetry(attemptsMade = 1, code = 503))
        assertTrue(policy.shouldRetry(attemptsMade = 3, code = 503))
        assertFalse(policy.shouldRetry(attemptsMade = 4, code = 503))
    }

    @Test
    fun shouldRetryIgnoresClientErrors() {
        assertFalse(policy.shouldRetry(attemptsMade = 1, code = 400))
        assertFalse(policy.shouldRetry(attemptsMade = 1, code = 200))
    }

    @Test
    fun executeReturnsFirstSuccessWithoutPausing() = runTest {
        var calls = 0
        val pauses = mutableListOf<Long>()
        val result = policy.execute(
            block = { calls++; HttpResponse(200, "ok") },
            pause = { pauses += it },
        )
        assertEquals(200, result.code)
        assertEquals(1, calls)
        assertTrue(pauses.isEmpty())
    }

    @Test
    fun executeRetriesTransientFailureThenSucceeds() = runTest {
        var calls = 0
        val pauses = mutableListOf<Long>()
        val result = policy.execute(
            block = {
                calls++
                if (calls < 3) HttpResponse(503, "busy") else HttpResponse(200, "done")
            },
            pause = { pauses += it },
        )
        assertEquals("done", result.body)
        assertEquals(3, calls)
        assertEquals(listOf(500L, 1_000L), pauses)
    }

    @Test
    fun executeReturnsLastResponseWhenAttemptsRunOut() = runTest {
        var calls = 0
        val result = policy.execute(
            block = { calls++; HttpResponse(429, "slow down") },
            pause = {},
        )
        assertEquals(4, calls)
        assertEquals(429, result.code)
    }

    @Test
    fun executeDoesNotRetryClientError() = runTest {
        var calls = 0
        val result = policy.execute(
            block = { calls++; HttpResponse(404, "missing") },
            pause = {},
        )
        assertEquals(1, calls)
        assertEquals(404, result.code)
    }

    @Test
    fun executeTreatsIoExceptionAsNetworkError() = runTest {
        var calls = 0
        val result = policy.execute(
            block = {
                calls++
                if (calls == 1) throw IOException("reset by peer") else HttpResponse(200, "ok")
            },
            pause = {},
        )
        assertEquals(2, calls)
        assertEquals(200, result.code)
    }

    @Test
    fun executeReportsNetworkErrorMessageWhenAllTriesFail() = runTest {
        val result = RetryPolicy(maxAttempts = 2).execute(
            block = { throw IOException("unreachable") },
            pause = {},
        )
        assertEquals(RetryPolicy.NETWORK_ERROR, result.code)
        assertEquals("unreachable", result.body)
    }

    @Test
    fun retryAfterSecondsParses() {
        assertEquals(2_000L, RetryPolicy.parseRetryAfterMillis("2"))
        assertEquals(0L, RetryPolicy.parseRetryAfterMillis(" 0 "))
    }

    @Test
    fun retryAfterRejectsDatesNegativesAndGarbage() {
        assertNull(RetryPolicy.parseRetryAfterMillis(null))
        assertNull(RetryPolicy.parseRetryAfterMillis(""))
        assertNull(RetryPolicy.parseRetryAfterMillis("-5"))
        assertNull(RetryPolicy.parseRetryAfterMillis("Wed, 21 Oct 2026 07:28:00 GMT"))
        assertNull(RetryPolicy.parseRetryAfterMillis("soon"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroAttempts() {
        RetryPolicy(maxAttempts = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMaxBelowInitialDelay() {
        RetryPolicy(initialDelayMillis = 1_000L, maxDelayMillis = 500L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShrinkingMultiplier() {
        RetryPolicy(multiplier = 0.5)
    }
}
