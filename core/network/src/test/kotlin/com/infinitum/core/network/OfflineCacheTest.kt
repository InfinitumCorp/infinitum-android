package com.infinitum.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class OfflineCacheTest {

    /** A clock the test moves by hand. */
    private class FakeClock(var now: Long = 1_000L) {
        fun read(): Long = now
    }

    private fun cache(
        clock: FakeClock,
        fresh: Long = 100L,
        stale: Long = 400L,
        maxEntries: Int = 128,
    ) = OfflineCache<String, String>(
        freshMillis = fresh,
        staleMillis = stale,
        maxEntries = maxEntries,
        clock = clock::read,
    )

    @Test
    fun missingKeyIsMissing() {
        val c = cache(FakeClock())
        assertEquals(OfflineCache.Lookup.Missing, c.lookup("nope"))
    }

    @Test
    fun entryIsFreshUntilFreshWindowEnds() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "one")

        clock.now += 100L
        assertEquals(OfflineCache.Lookup.Fresh("one"), c.lookup("a"))
    }

    @Test
    fun entryIsStaleAfterFreshWindowAndStillServedWhileOffline() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "one")

        clock.now += 101L
        assertEquals(OfflineCache.Lookup.Stale("one"), c.lookup("a"))
        clock.now += 399L // age 500, still inside fresh(100) + stale(400)
        assertEquals(OfflineCache.Lookup.Stale("one"), c.lookup("a"))
    }

    @Test
    fun entryIsMissingAfterBothWindowsEnd_andIsRemoved() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "one")

        clock.now += 501L
        assertEquals(OfflineCache.Lookup.Missing, c.lookup("a"))
        assertEquals(0, c.size())
    }

    @Test
    fun getFreshReturnsNullForStaleEntries() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "one")
        assertEquals("one", c.getFresh("a"))

        clock.now += 200L
        assertNull(c.getFresh("a"))
    }

    @Test
    fun zeroStaleWindowBehavesLikeAPlainTtl() {
        val clock = FakeClock()
        val c = cache(clock, fresh = 50L, stale = 0L)
        c.put("a", "one")

        clock.now += 51L
        assertEquals(OfflineCache.Lookup.Missing, c.lookup("a"))
    }

    @Test
    fun putReplacesValueAndResetsAge() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "old")
        clock.now += 90L
        c.put("a", "new")
        clock.now += 90L // 90 since the second put, so still fresh
        assertEquals("new", c.getFresh("a"))
    }

    @Test
    fun leastRecentlyUsedEntryIsEvictedFirst() {
        val clock = FakeClock()
        val c = cache(clock, maxEntries = 2)
        c.put("a", "1")
        c.put("b", "2")
        // Touch "a" so "b" becomes the least recently used.
        assertEquals("1", c.getFresh("a"))
        c.put("c", "3")

        assertEquals(2, c.size())
        assertNull(c.getFresh("b"))
        assertEquals("1", c.getFresh("a"))
        assertEquals("3", c.getFresh("c"))
    }

    @Test
    fun clockGoingBackwardsIsTreatedAsFresh() {
        val clock = FakeClock(now = 1_000L)
        val c = cache(clock)
        c.put("a", "one")
        clock.now = 500L // age is negative
        assertEquals(OfflineCache.Lookup.Fresh("one"), c.lookup("a"))
    }

    @Test
    fun removeAndClearDropEntries() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("a", "1")
        c.put("b", "2")
        c.remove("a")
        assertEquals(OfflineCache.Lookup.Missing, c.lookup("a"))
        assertEquals(1, c.size())
        c.clear()
        assertEquals(0, c.size())
    }

    @Test
    fun evictExpiredRemovesOnlyEntriesPastBothWindows() {
        val clock = FakeClock()
        val c = cache(clock)
        c.put("old", "x")
        clock.now += 300L
        c.put("newer", "y")
        clock.now += 300L // "old" age 600 (expired), "newer" age 300 (stale)

        assertEquals(1, c.evictExpired())
        assertEquals(1, c.size())
        assertEquals(OfflineCache.Lookup.Stale("y"), c.lookup("newer"))
    }

    @Test
    fun constructorRejectsBadArguments() {
        assertThrows(IllegalArgumentException::class.java) {
            OfflineCache<String, String>(freshMillis = -1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineCache<String, String>(freshMillis = 1L, staleMillis = -1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineCache<String, String>(freshMillis = 1L, maxEntries = 0)
        }
    }

    @Test
    fun hugeFreshAndStaleWindowsDoNotOverflowIntoExpiry() {
        val clock = FakeClock()
        val c = OfflineCache<String, String>(
            freshMillis = Long.MAX_VALUE / 2 + 1,
            staleMillis = Long.MAX_VALUE / 2 + 1,
            clock = clock::read,
        )
        c.put("a", "one")
        clock.now += Long.MAX_VALUE / 2 + 10 // past the fresh window, well inside the stale one

        assertEquals(0, c.evictExpired())
        assertEquals(OfflineCache.Lookup.Stale("one"), c.lookup("a"))
    }

    @Test
    fun defaultClockReadsWallTimeWithoutError() {
        val c = OfflineCache<String, String>(freshMillis = 60_000L)
        c.put("a", "one")
        assertTrue(c.getFresh("a") == "one")
    }
}
