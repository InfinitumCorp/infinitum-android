package com.infinitum.cumulus

import java.util.Locale

/**
 * Human-readable sizes for Cumulus://Cloud. Pure Kotlin so it is testable without Android.
 * Uses decimal (SI) units, the same convention storage plans advertise: 1 KB = 1,000 bytes.
 * Not wired to an existing screen: showing it would change existing copy, so that is left for William.
 */
object DriveSizeFormat {

    private val units = listOf("B", "KB", "MB", "GB", "TB")

    /** Formats [bytes] as a short label such as "812 KB" or "4.8 GB". Negative values are treated as 0. */
    fun format(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1_000L) return "$safe B"
        var value = safe.toDouble()
        var index = 0
        // Values of 100 and up print with no decimals, so 999.5 already rounds to "1000": roll over first.
        while (value >= 999.5 && index < units.lastIndex) {
            value /= 1_000.0
            index++
        }
        val digits = if (value >= 100.0) 0 else 1
        val text = String.format(Locale.ROOT, "%.${digits}f", value)
            .removeSuffix(".0")
        return "$text ${units[index]}"
    }

    /**
     * Share of [quotaBytes] in use, rounded down to a whole percent and capped at 100.
     * A zero or negative quota returns 100, so a broken quota never looks like free space.
     */
    fun usagePercent(usedBytes: Long, quotaBytes: Long): Int {
        if (quotaBytes <= 0L) return 100
        val used = usedBytes.coerceAtLeast(0L)
        if (used >= quotaBytes) return 100
        // used < quotaBytes here; divide first when used * 100 could overflow.
        return if (used <= Long.MAX_VALUE / 100L) (used * 100L / quotaBytes).toInt() else (used / (quotaBytes / 100L)).coerceAtMost(99L).toInt()
    }
}
