package com.infinitum.core.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ByteSizeFormatTest {

    @Test
    fun zeroAndSmallValuesAreWholeBytes() {
        assertEquals("0 B", ByteSizeFormat.format(0))
        assertEquals("512 B", ByteSizeFormat.format(512))
        assertEquals("1023 B", ByteSizeFormat.format(1023))
    }

    @Test
    fun binaryStepsUseOneDecimalBelowTen() {
        assertEquals("1 KB", ByteSizeFormat.format(1024))
        assertEquals("1.5 KB", ByteSizeFormat.format(1536))
        assertEquals("9.5 KB", ByteSizeFormat.format(9728))
    }

    @Test
    fun largerValuesRoundToWholeNumbers() {
        assertEquals("10 KB", ByteSizeFormat.format(10_240))
        assertEquals("1 MB", ByteSizeFormat.format(1_048_576))
        assertEquals("123 MB", ByteSizeFormat.format(123L * 1_048_576))
    }

    @Test
    fun decimalBaseUsesThousandSteps() {
        assertEquals("999 B", ByteSizeFormat.format(999, ByteSizeFormat.Base.DECIMAL))
        assertEquals("1 KB", ByteSizeFormat.format(1000, ByteSizeFormat.Base.DECIMAL))
        assertEquals("1.5 KB", ByteSizeFormat.format(1500, ByteSizeFormat.Base.DECIMAL))
        assertEquals("2.5 GB", ByteSizeFormat.format(2_500_000_000L, ByteSizeFormat.Base.DECIMAL))
    }

    @Test
    fun roundingNeverShowsAFullStepInTheSameUnit() {
        // 1023.999 KiB would round to 1024 KB; it must read as 1 MB.
        assertEquals("1 MB", ByteSizeFormat.format(1_048_575))
        // 999.95 KB decimal rounds to 1000 KB; it must read as 1 MB.
        assertEquals("1 MB", ByteSizeFormat.format(999_950, ByteSizeFormat.Base.DECIMAL))
    }

    @Test
    fun maxLongStopsAtExabytes() {
        assertEquals("8 EB", ByteSizeFormat.format(Long.MAX_VALUE))
    }

    @Test
    fun negativeSizesAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { ByteSizeFormat.format(-1) }
    }
}

class RelativeTimeTest {

    @Test
    fun farApartInstantsDoNotOverflowIntoTheWrongBucket() {
        assertEquals("over a month ago", RelativeTime.describe(1_700_000_000_000L, Long.MIN_VALUE))
        assertEquals("just now", RelativeTime.describe(Long.MIN_VALUE, 1_700_000_000_000L))
        assertEquals("over a month ago", RelativeTime.describe(Long.MAX_VALUE, -1L))
    }

    private val now = 1_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun underAMinuteIsJustNow() {
        assertEquals("just now", RelativeTime.describe(now, now))
        assertEquals("just now", RelativeTime.describe(now, now - 59_999))
    }

    @Test
    fun futureTimestampsReadAsJustNow() {
        assertEquals("just now", RelativeTime.describe(now, now + 5 * minute))
    }

    @Test
    fun minutesHoursDaysWeeksAndMonths() {
        assertEquals("1 min ago", RelativeTime.describe(now, now - minute))
        assertEquals("59 min ago", RelativeTime.describe(now, now - 59 * minute))
        assertEquals("2 h ago", RelativeTime.describe(now, now - 2 * hour))
        assertEquals("3 d ago", RelativeTime.describe(now, now - 3 * day))
        assertEquals("2 wk ago", RelativeTime.describe(now, now - 14 * day))
        assertEquals("over a month ago", RelativeTime.describe(now, now - 45 * day))
    }
}

class StorageQuotaTest {

    @Test
    fun unknownWhenTotalIsZero() {
        assertEquals(StorageQuota.Level.UNKNOWN, StorageQuota.level(0, 0))
        assertEquals(null, StorageQuota.percentUsed(5, 0))
    }

    @Test
    fun levelBoundaries() {
        assertEquals(StorageQuota.Level.OK, StorageQuota.level(0, 100))
        assertEquals(StorageQuota.Level.OK, StorageQuota.level(79, 100))
        assertEquals(StorageQuota.Level.NEAR_FULL, StorageQuota.level(80, 100))
        assertEquals(StorageQuota.Level.NEAR_FULL, StorageQuota.level(99, 100))
        assertEquals(StorageQuota.Level.FULL, StorageQuota.level(100, 100))
        assertEquals(StorageQuota.Level.FULL, StorageQuota.level(150, 100))
    }

    @Test
    fun percentRoundsDownAndCapsAt100() {
        assertEquals(25, StorageQuota.percentUsed(50, 200))
        assertEquals(33, StorageQuota.percentUsed(1, 3))
        assertEquals(100, StorageQuota.percentUsed(300, 200))
    }

    @Test
    fun negativeInputsAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { StorageQuota.level(-1, 10) }
        assertThrows(IllegalArgumentException::class.java) { StorageQuota.percentUsed(1, -10) }
    }

    @Test
    fun quotaPercentDoesNotOverflowForHugeSizes() {
        val total = Long.MAX_VALUE
        val used = Long.MAX_VALUE / 10 * 9 // 90 percent, far past Long.MAX_VALUE / 100
        assertEquals(StorageQuota.Level.NEAR_FULL, StorageQuota.level(used, total))
        assertEquals(90, StorageQuota.percentUsed(used, total))
        assertEquals(StorageQuota.Level.OK, StorageQuota.level(Long.MAX_VALUE / 2, total))
    }
}
