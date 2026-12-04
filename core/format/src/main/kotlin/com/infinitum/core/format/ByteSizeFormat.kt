package com.infinitum.core.format

/**
 * Pure, offline byte-size text for storage and download sizes (Cumulus, HRVST, Veil downloads).
 *
 * No network, no disk, no clock, no Android types. Output does not depend on device locale:
 * decimal point is always `.`.
 *
 * - [Base.BINARY] uses 1024 steps (KiB-style labels written as KB, MB, GB...), the usual
 *   storage-quota convention. [Base.DECIMAL] uses 1000 steps, the usual download-size convention.
 * - Values under one unit are shown as whole units (`512 B`). Values below 10 of a unit keep one
 *   decimal (`1.5 KB`); larger values round to a whole number (`10 KB`).
 * - Rounding never shows `1024 KB`: a value that rounds up to the next step is shown in the next unit.
 * - Negative sizes are refused with [IllegalArgumentException].
 */
object ByteSizeFormat {

    enum class Base(internal val step: Double) {
        BINARY(1024.0),
        DECIMAL(1000.0),
    }

    private val UNITS = listOf("B", "KB", "MB", "GB", "TB", "PB", "EB")

    fun format(bytes: Long, base: Base = Base.BINARY): String {
        require(bytes >= 0) { "byte size must not be negative: $bytes" }
        val step = base.step
        if (bytes < step) return "$bytes B"

        var index = 0
        var value = bytes.toDouble()
        while (value >= step && index < UNITS.lastIndex) {
            value /= step
            index++
        }

        var rounded = roundForDisplay(value)
        if (rounded >= step && index < UNITS.lastIndex) {
            value /= step
            index++
            rounded = roundForDisplay(value)
        }
        return render(rounded) + " " + UNITS[index]
    }

    /** One decimal below 10, whole number from 10 up. */
    private fun roundForDisplay(value: Double): Double =
        if (value < 10.0) Math.round(value * 10.0) / 10.0 else Math.round(value).toDouble()

    private fun render(value: Double): String {
        if (value >= 10.0) return Math.round(value).toString()
        val tenths = Math.round(value * 10.0)
        val whole = tenths / 10
        val fraction = tenths % 10
        return if (fraction == 0L) whole.toString() else "$whole.$fraction"
    }
}
