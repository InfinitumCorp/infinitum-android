package com.infinitum.core.a11y

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Offline WCAG 2.x colour contrast checks for Infinitum screens.
 *
 * Colours are packed ARGB ints (0xAARRGGBB), the same form Compose and Android use.
 * Only fully opaque colours are accepted: a translucent colour has no single contrast
 * ratio, so it is refused instead of guessed (fail closed).
 *
 * Pure Kotlin: no Android, no clock, no network, no state.
 */
object Contrast {

    /** WCAG 2.x thresholds. Large text is 18pt, or 14pt bold, and above. */
    const val AA_NORMAL = 4.5
    const val AA_LARGE = 3.0
    const val AAA_NORMAL = 7.0
    const val AAA_LARGE = 4.5

    /** Result of comparing one foreground colour with one background colour. */
    data class Report(
        val ratio: Double,
        val passesAaNormal: Boolean,
        val passesAaLarge: Boolean,
        val passesAaaNormal: Boolean,
        val passesAaaLarge: Boolean,
    )

    /** WCAG relative luminance (0.0 black .. 1.0 white) of an opaque ARGB colour. */
    fun relativeLuminance(argb: Int): Double {
        requireOpaque(argb)
        val r = linearize((argb shr 16) and 0xFF)
        val g = linearize((argb shr 8) and 0xFF)
        val b = linearize(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Contrast ratio between two opaque colours, always in 1.0..21.0. Order does not matter. */
    fun ratio(first: Int, second: Int): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Full WCAG report for text drawn in [foreground] on [background]. */
    fun report(foreground: Int, background: Int): Report {
        val r = ratio(foreground, background)
        return Report(
            ratio = r,
            passesAaNormal = r >= AA_NORMAL,
            passesAaLarge = r >= AA_LARGE,
            passesAaaNormal = r >= AAA_NORMAL,
            passesAaaLarge = r >= AAA_LARGE,
        )
    }

    private fun linearize(channel: Int): Double {
        val s = channel / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    private fun requireOpaque(argb: Int) {
        val alpha = (argb ushr 24) and 0xFF
        require(alpha == 0xFF) { "Only opaque colours have a contrast ratio (alpha was $alpha)." }
    }
}
