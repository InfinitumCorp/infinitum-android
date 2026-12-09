package com.infinitum.core.offline

/**
 * Pure, offline decision for a queued request that failed or could not be sent.
 *
 * No network, disk, clock or Android types are used: the host passes in the attempt count,
 * the time of the last failure, the current time and whether the device is online.
 * Backoff doubles from [BASE_DELAY_MS] and is capped at [MAX_DELAY_MS]. After [MAX_ATTEMPTS]
 * the request is given up, so a broken item never retries forever.
 */
sealed class RetryDecision {
    /** Send now. */
    object RunNow : RetryDecision()

    /** Keep the item queued until [atMillis]. */
    data class WaitUntil(val atMillis: Long) : RetryDecision()

    /** Keep the item queued until the device is back online. */
    object HoldOffline : RetryDecision()

    /** Stop retrying and surface the failure. */
    object GiveUp : RetryDecision()
}

object OfflineRetryPolicy {

    const val BASE_DELAY_MS = 2_000L
    const val MAX_DELAY_MS = 300_000L
    const val MAX_ATTEMPTS = 8

    /**
     * @param attempts failed attempts so far (0 means never tried).
     * @param lastFailureMillis time of the most recent failure, or null if never tried.
     * @param nowMillis current time.
     * @param online whether the device currently has connectivity.
     */
    fun decide(
        attempts: Int,
        lastFailureMillis: Long?,
        nowMillis: Long,
        online: Boolean,
    ): RetryDecision {
        if (attempts < 0 || lastFailureMillis == null && attempts > 0) {
            // Inconsistent state: refuse rather than guess.
            return RetryDecision.GiveUp
        }
        if (attempts >= MAX_ATTEMPTS) return RetryDecision.GiveUp
        if (!online) return RetryDecision.HoldOffline
        if (attempts == 0 || lastFailureMillis == null) return RetryDecision.RunNow

        val delay = backoffMillis(attempts)
        // Saturate: a huge stored timestamp must not overflow into a negative "due" that runs at once.
        val due = if (lastFailureMillis > Long.MAX_VALUE - delay) Long.MAX_VALUE else lastFailureMillis + delay
        val clockSkewed = nowMillis < lastFailureMillis
        return if (clockSkewed || nowMillis >= due) RetryDecision.RunNow
        else RetryDecision.WaitUntil(due)
    }

    /** Delay after the given number of failed attempts (at least 1). */
    fun backoffMillis(attempts: Int): Long {
        val shift = (attempts - 1).coerceIn(0, 20)
        return (BASE_DELAY_MS shl shift).coerceAtMost(MAX_DELAY_MS)
    }
}
