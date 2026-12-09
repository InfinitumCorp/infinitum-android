package com.infinitum.core.offline

import com.infinitum.core.offline.OfflineRetryPolicy.BASE_DELAY_MS
import com.infinitum.core.offline.OfflineRetryPolicy.MAX_ATTEMPTS
import com.infinitum.core.offline.OfflineRetryPolicy.MAX_DELAY_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRetryPolicyTest {

    @Test
    fun neverTriedAndOnlineRunsNow() {
        assertEquals(RetryDecision.RunNow, OfflineRetryPolicy.decide(0, null, 1_000L, true))
    }

    @Test
    fun offlineHoldsEvenWhenNeverTried() {
        assertEquals(RetryDecision.HoldOffline, OfflineRetryPolicy.decide(0, null, 1_000L, false))
    }

    @Test
    fun offlineHoldsAfterFailures() {
        assertEquals(RetryDecision.HoldOffline, OfflineRetryPolicy.decide(2, 1_000L, 2_000L, false))
    }

    @Test
    fun waitsUntilBackoffElapses() {
        val d = OfflineRetryPolicy.decide(1, 10_000L, 11_000L, true)
        assertEquals(RetryDecision.WaitUntil(10_000L + BASE_DELAY_MS), d)
    }

    @Test
    fun runsOnceBackoffElapses() {
        assertEquals(RetryDecision.RunNow, OfflineRetryPolicy.decide(1, 10_000L, 12_000L, true))
    }

    @Test
    fun backoffDoublesAndCaps() {
        assertEquals(2_000L, OfflineRetryPolicy.backoffMillis(1))
        assertEquals(4_000L, OfflineRetryPolicy.backoffMillis(2))
        assertEquals(8_000L, OfflineRetryPolicy.backoffMillis(3))
        assertEquals(MAX_DELAY_MS, OfflineRetryPolicy.backoffMillis(50))
        assertEquals(BASE_DELAY_MS, OfflineRetryPolicy.backoffMillis(0))
    }

    @Test
    fun givesUpAtMaxAttempts() {
        assertEquals(RetryDecision.GiveUp, OfflineRetryPolicy.decide(MAX_ATTEMPTS, 1L, 1_000_000L, true))
        assertEquals(RetryDecision.GiveUp, OfflineRetryPolicy.decide(MAX_ATTEMPTS + 3, 1L, 1_000_000L, false))
    }

    @Test
    fun negativeAttemptsGiveUp() {
        assertEquals(RetryDecision.GiveUp, OfflineRetryPolicy.decide(-1, null, 0L, true))
    }

    @Test
    fun failuresWithoutTimestampGiveUp() {
        assertEquals(RetryDecision.GiveUp, OfflineRetryPolicy.decide(2, null, 0L, true))
    }

    @Test
    fun clockSkewBeforeLastFailureRunsNow() {
        assertEquals(RetryDecision.RunNow, OfflineRetryPolicy.decide(3, 50_000L, 40_000L, true))
    }

    @Test
    fun waitIsBoundedByCap() {
        val last = 1_000L
        // Attempts just below the give-up limit: the wait must never exceed the cap.
        val d = OfflineRetryPolicy.decide(MAX_ATTEMPTS - 1, last, last + 1L, true)
        assertTrue(d is RetryDecision.WaitUntil)
        assertTrue((d as RetryDecision.WaitUntil).atMillis - last <= MAX_DELAY_MS)
    }

    @Test
    fun hugeLastFailureTimestampDoesNotOverflowIntoRunNow() {
        val last = Long.MAX_VALUE - 1_000L
        val decision = OfflineRetryPolicy.decide(3, last, last + 500L, true)
        assertEquals(RetryDecision.WaitUntil(Long.MAX_VALUE), decision)
    }
}
