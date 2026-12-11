package com.infinitum.core.persist

import org.json.JSONObject

/**
 * Strict readers for optional fields in saved snapshots.
 *
 * `org.json` turns a JSON `null` into the text "null" in `getString`, and coerces numbers and
 * booleans to text, so `if (has(key)) getString(key) else null` restores damaged data as real
 * values. These read a missing key or a JSON `null` as Kotlin null and throw on any other type.
 */
fun JSONObject.optionalString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return get(key) as? String ?: throw IllegalArgumentException("$key is not text")
}

/** Missing or JSON `null` is null; anything other than a whole number in Int range throws. */
fun JSONObject.optionalInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val value = get(key)
    // org.json versions differ in the Number type they produce (Integer, Long, Double, BigDecimal).
    val number = (value as? Number ?: throw IllegalArgumentException("$key is not a number")).toDouble()
    require(number == Math.floor(number) && number >= Int.MIN_VALUE && number <= Int.MAX_VALUE) {
        "$key is not a whole number"
    }
    return number.toInt()
}
