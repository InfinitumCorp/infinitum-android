package com.infinitum.core.format

/**
 * Pure storage-quota level for a usage bar or a warning banner (Cumulus Drive, device storage).
 *
 * - [Level.OK]: under 80 percent used.
 * - [Level.NEAR_FULL]: 80 percent up to, not including, 100 percent.
 * - [Level.FULL]: 100 percent or more.
 * - [Level.UNKNOWN]: the total is zero or unknown, so no level can be given.
 *
 * Used bytes above the total count as full, never above 100 percent.
 * Negative inputs are refused with [IllegalArgumentException].
 */
object StorageQuota {

    enum class Level { OK, NEAR_FULL, FULL, UNKNOWN }

    const val NEAR_FULL_PERCENT = 80

    fun level(usedBytes: Long, totalBytes: Long): Level {
        require(usedBytes >= 0) { "used bytes must not be negative: $usedBytes" }
        require(totalBytes >= 0) { "total bytes must not be negative: $totalBytes" }
        if (totalBytes == 0L) return Level.UNKNOWN
        if (usedBytes >= totalBytes) return Level.FULL
        val percent = percentOf(usedBytes, totalBytes)
        return if (percent >= NEAR_FULL_PERCENT) Level.NEAR_FULL else Level.OK
    }

    /** Percent used, 0 to 100, rounded down. Returns null when the total is zero. */
    fun percentUsed(usedBytes: Long, totalBytes: Long): Int? {
        require(usedBytes >= 0) { "used bytes must not be negative: $usedBytes" }
        require(totalBytes >= 0) { "total bytes must not be negative: $totalBytes" }
        if (totalBytes == 0L) return null
        return minOf(100L, percentOf(usedBytes, totalBytes)).toInt()
    }

    /** used * 100 / total, rounded down, without overflowing for sizes past Long.MAX_VALUE / 100. */
    private fun percentOf(usedBytes: Long, totalBytes: Long): Long =
        if (usedBytes <= Long.MAX_VALUE / 100) usedBytes * 100 / totalBytes
        else Math.floor(usedBytes.toDouble() * 100.0 / totalBytes.toDouble()).toLong()
}
