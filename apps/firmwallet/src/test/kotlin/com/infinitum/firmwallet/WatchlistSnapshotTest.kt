package com.infinitum.firmwallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WatchlistSnapshotTest {

    private fun fresh() = TokenWatchlist(listOf("ETH", "USDC"))

    @Test
    fun editsSurviveARoundTrip() {
        val list = fresh()
        list.remove("ETH")
        list.add("btc")

        val restored = fresh()
        WatchlistSnapshot.restore(WatchlistSnapshot.encode(list), restored)

        assertEquals(listOf("USDC", "BTC"), restored.all())
    }

    @Test
    fun anEmptiedListStaysEmpty() {
        val list = fresh()
        list.remove("ETH")
        list.remove("USDC")

        val restored = fresh()
        WatchlistSnapshot.restore(WatchlistSnapshot.encode(list), restored)

        assertEquals(emptyList<String>(), restored.all())
    }

    @Test
    fun savedSymbolsAreCheckedLikeTypedOnes() {
        val list = fresh()
        WatchlistSnapshot.restore("""{"version":1,"symbols":["sol","SOL","bad symbol",""]}""", list)
        assertEquals(listOf("SOL"), list.all())
    }

    @Test
    fun damagedDataThrowsAndChangesNothing() {
        val list = fresh()
        assertThrows(Exception::class.java) { WatchlistSnapshot.restore("""{"version":1}""", list) }
        assertEquals(listOf("ETH", "USDC"), list.all())
    }

    @Test
    fun everyChangeTicksTheRevision() {
        val list = fresh()
        var seen = list.revision.value
        for (change in listOf<() -> Unit>({ list.add("SOL") }, { list.remove("SOL") }, { list.reset() })) {
            change()
            assertNotEquals(seen, list.revision.value)
            seen = list.revision.value
        }
    }
}
