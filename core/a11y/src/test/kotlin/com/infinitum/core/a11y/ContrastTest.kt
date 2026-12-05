package com.infinitum.core.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val accent = 0xFF2454DD.toInt()
    private val slate = 0xFF5B6270.toInt()
    private val danger = 0xFFB3261E.toInt()

    @Test
    fun `black on white is the maximum 21 to 1`() {
        assertEquals(21.0, Contrast.ratio(black, white), 1e-9)
    }

    @Test
    fun `identical colours give 1 to 1`() {
        assertEquals(1.0, Contrast.ratio(accent, accent), 1e-9)
    }

    @Test
    fun `ratio does not depend on argument order`() {
        assertEquals(Contrast.ratio(accent, white), Contrast.ratio(white, accent), 1e-12)
    }

    @Test
    fun `relative luminance of white and black are exact`() {
        assertEquals(1.0, Contrast.relativeLuminance(white), 1e-9)
        assertEquals(0.0, Contrast.relativeLuminance(black), 1e-9)
    }

    @Test
    fun `classic 4_54 to 1 grey passes AA normal`() {
        // #767676 on white is the well-known lightest grey that meets AA for normal text.
        val grey = 0xFF767676.toInt()
        val ratio = Contrast.ratio(grey, white)
        assertTrue("ratio was $ratio", ratio >= 4.5 && ratio < 4.6)
        assertTrue(Contrast.report(grey, white).passesAaNormal)
    }

    @Test
    fun `#777777 just misses AA normal`() {
        val grey = 0xFF777777.toInt()
        val ratio = Contrast.ratio(grey, white)
        assertTrue("ratio was $ratio", ratio < 4.5 && ratio > 4.4)
        assertFalse(Contrast.report(grey, white).passesAaNormal)
    }

    @Test
    fun `about 3 to 1 grey passes only large text AA`() {
        val grey = 0xFF949494.toInt()
        val report = Contrast.report(grey, white)
        assertTrue("ratio was ${report.ratio}", report.ratio in 2.95..3.15)
        assertTrue(report.passesAaLarge)
        assertFalse(report.passesAaNormal)
        assertFalse(report.passesAaaLarge)
    }

    @Test
    fun `Infinitum ink on paper passes AAA at every size`() {
        val report = Contrast.report(black, white)
        assertTrue(report.passesAaNormal)
        assertTrue(report.passesAaLarge)
        assertTrue(report.passesAaaNormal)
        assertTrue(report.passesAaaLarge)
    }

    @Test
    fun `Infinitum accent blue passes AA normal but not AAA normal`() {
        val report = Contrast.report(accent, white)
        assertTrue("ratio was ${report.ratio}", report.ratio in 6.0..6.4)
        assertTrue(report.passesAaNormal)
        assertFalse(report.passesAaaNormal)
    }

    @Test
    fun `Infinitum slate and danger red both pass AA normal on white`() {
        assertTrue(Contrast.report(slate, white).passesAaNormal)
        assertTrue(Contrast.report(danger, white).passesAaNormal)
    }

    @Test
    fun `translucent colour is refused instead of guessed`() {
        val halfBlack = 0x80000000.toInt()
        assertThrows(IllegalArgumentException::class.java) {
            Contrast.relativeLuminance(halfBlack)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Contrast.ratio(halfBlack, white)
        }
    }

    @Test
    fun `thresholds match the WCAG 2 numbers`() {
        assertEquals(4.5, Contrast.AA_NORMAL, 0.0)
        assertEquals(3.0, Contrast.AA_LARGE, 0.0)
        assertEquals(7.0, Contrast.AAA_NORMAL, 0.0)
        assertEquals(4.5, Contrast.AAA_LARGE, 0.0)
    }
}
