package com.infinitum.core.network

/**
 * In-memory cache with a fresh window and a stale window, for offline reads.
 *
 * An entry is [Lookup.Fresh] for [freshMillis] after it was stored, [Lookup.Stale] for a further
 * [staleMillis] (so the app can show last-known data while offline and refresh when it can), and
 * [Lookup.Missing] after that. Least-recently-used entries are dropped once [maxEntries] is reached.
 *
 * Pure Kotlin and in memory only: nothing is written to disk or sent anywhere. Thread-safe.
 * The [clock] is injectable so tests do not depend on wall time.
 */
class OfflineCache<K, V>(
    private val freshMillis: Long,
    private val staleMillis: Long = 0L,
    private val maxEntries: Int = 128,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(freshMillis >= 0L) { "freshMillis must not be negative" }
        require(staleMillis >= 0L) { "staleMillis must not be negative" }
        require(maxEntries >= 1) { "maxEntries must be at least 1" }
    }

    private class Entry<V>(val value: V, val storedAt: Long)

    // fresh + stale, saturated so a "keep forever" window (Long.MAX_VALUE) cannot overflow to negative
    // and make every entry look expired.
    private val expiresAfterMillis: Long =
        if (staleMillis > Long.MAX_VALUE - freshMillis) Long.MAX_VALUE else freshMillis + staleMillis

    sealed class Lookup<out V> {
        data class Fresh<V>(val value: V) : Lookup<V>()
        data class Stale<V>(val value: V) : Lookup<V>()
        data object Missing : Lookup<Nothing>()
    }

    // Access-ordered map: iteration starts with the least recently used key.
    private val entries = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun put(key: K, value: V) {
        entries[key] = Entry(value, clock())
    }

    /** Returns the entry for [key] and marks it as recently used. Expired entries are removed. */
    @Synchronized
    fun lookup(key: K): Lookup<V> {
        val entry = entries[key] ?: return Lookup.Missing
        val age = clock() - entry.storedAt
        return when {
            age < 0L -> {
                // The clock went backwards: treat the entry as fresh rather than trust a bad age.
                Lookup.Fresh(entry.value)
            }
            age <= freshMillis -> Lookup.Fresh(entry.value)
            age <= expiresAfterMillis -> Lookup.Stale(entry.value)
            else -> {
                entries.remove(key)
                Lookup.Missing
            }
        }
    }

    /** Returns the fresh value only, or null when the entry is stale or missing. */
    fun getFresh(key: K): V? = (lookup(key) as? Lookup.Fresh)?.value

    @Synchronized
    fun remove(key: K) {
        entries.remove(key)
    }

    /** Drops every entry whose stale window has also ended. Returns how many were removed. */
    @Synchronized
    fun evictExpired(): Int {
        val now = clock()
        val iterator = entries.entries.iterator()
        var removed = 0
        while (iterator.hasNext()) {
            val age = now - iterator.next().value.storedAt
            if (age > expiresAfterMillis) {
                iterator.remove()
                removed++
            }
        }
        return removed
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size
}
