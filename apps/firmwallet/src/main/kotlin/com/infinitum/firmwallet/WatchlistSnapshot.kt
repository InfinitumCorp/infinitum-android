package com.infinitum.firmwallet

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the token watchlist. */
object WatchlistSnapshot {

    private const val VERSION = 1

    fun encode(watchlist: TokenWatchlist): String = JSONObject()
        .put("version", VERSION)
        .put("symbols", JSONArray().also { a -> watchlist.all().forEach { a.put(it) } })
        .toString()

    /** Throws, leaving the list untouched, when [data] is not a snapshot this build can read. */
    fun restore(data: String, watchlist: TokenWatchlist) {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val symbols = json.getJSONArray("symbols")
        watchlist.restore(List(symbols.length()) { symbols.getString(it) })
    }
}
