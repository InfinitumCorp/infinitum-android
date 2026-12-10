package com.infinitum.core.format

/**
 * Pure, offline "time ago" text for lists (last opened, last synced, last seen).
 *
 * The caller passes both instants in epoch milliseconds, so the output is deterministic and
 * testable. No clock is read here, no network, no Android types, no locale.
 *
 * Buckets, from the newest:
 * - under 1 minute: `just now`
 * - under 1 hour: `N min ago`
 * - under 1 day: `N h ago`
 * - under 1 week: `N d ago`
 * - under 30 days: `N wk ago`
 * - older: `over a month ago`
 *
 * A timestamp in the future (device clock skew) reads as `just now` and is never shown as a negative age.
 */
object RelativeTime {

    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS
    private const val WEEK_MS = 7 * DAY_MS
    private const val MONTH_MS = 30 * DAY_MS

    fun describe(nowMillis: Long, thenMillis: Long): String {
        // Subtracting far-apart instants (a Long.MIN_VALUE "never" sentinel, a corrupt timestamp) can
        // overflow and flip the sign, so a very old time would read as "just now" or the reverse.
        val age = try {
            Math.subtractExact(nowMillis, thenMillis)
        } catch (e: ArithmeticException) {
            if (thenMillis > nowMillis) return "just now" else Long.MAX_VALUE
        }
        if (age < MINUTE_MS) return "just now"
        return when {
            age < HOUR_MS -> "${age / MINUTE_MS} min ago"
            age < DAY_MS -> "${age / HOUR_MS} h ago"
            age < WEEK_MS -> "${age / DAY_MS} d ago"
            age < MONTH_MS -> "${age / WEEK_MS} wk ago"
            else -> "over a month ago"
        }
    }
}
