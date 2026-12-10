package com.infinitum.cumulus

import org.junit.Assert.assertEquals
import org.junit.Test

class DriveSizeFormatTest {

    @Test
    fun smallSizesStayInBytes() {
        assertEquals("0 B", DriveSizeFormat.format(0L))
        assertEquals("999 B", DriveSizeFormat.format(999L))
    }

    @Test
    fun negativeSizeIsTreatedAsZero() {
        assertEquals("0 B", DriveSizeFormat.format(-5L))
    }

    @Test
    fun decimalUnitsMatchStoragePlanConvention() {
        assertEquals("1 KB", DriveSizeFormat.format(1_000L))
        assertEquals("812 KB", DriveSizeFormat.format(812_000L))
        assertEquals("3.4 MB", DriveSizeFormat.format(3_400_000L))
        assertEquals("220 MB", DriveSizeFormat.format(220_000_000L))
    }

    @Test
    fun valueThatWouldRoundToThousandRollsOverToNextUnit() {
        assertEquals("1 MB", DriveSizeFormat.format(999_999L))
        assertEquals("1 MB", DriveSizeFormat.format(999_600L))
        assertEquals("1 MB", DriveSizeFormat.format(999_500L))
        assertEquals("999 KB", DriveSizeFormat.format(999_499L))
        assertEquals("1 GB", DriveSizeFormat.format(999_700_000L))
    }

    @Test
    fun usagePercentDoesNotOverflowForHugeSizes() {
        assertEquals(100, DriveSizeFormat.usagePercent(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(50, DriveSizeFormat.usagePercent(Long.MAX_VALUE / 2, Long.MAX_VALUE))
        assertEquals(100, DriveSizeFormat.usagePercent(Long.MAX_VALUE, 1_000L))
    }

    @Test
    fun fiveGigabyteQuotaFormatsAsGigabytes() {
        assertEquals("5.4 GB", DriveSizeFormat.format(DemoDrive.QUOTA_BYTES))
    }

    @Test
    fun hugeValueCapsAtTerabytes() {
        assertEquals("9223372 TB", DriveSizeFormat.format(Long.MAX_VALUE))
    }

    @Test
    fun usagePercentIsWholeAndCappedAtHundred() {
        assertEquals(50, DriveSizeFormat.usagePercent(50L, 100L))
        assertEquals(99, DriveSizeFormat.usagePercent(999L, 1_000L))
        assertEquals(100, DriveSizeFormat.usagePercent(250L, 100L))
    }

    @Test
    fun brokenQuotaReadsAsFull() {
        assertEquals(100, DriveSizeFormat.usagePercent(10L, 0L))
        assertEquals(100, DriveSizeFormat.usagePercent(10L, -1L))
    }

    @Test
    fun negativeUsageReadsAsZeroPercent() {
        assertEquals(0, DriveSizeFormat.usagePercent(-10L, 100L))
    }
}
