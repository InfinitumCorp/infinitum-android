package com.infinitum.hrvst

import com.infinitum.core.persist.optionalInt
import com.infinitum.core.persist.optionalString
import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the captures and their review decisions. Pure JSON, so it is testable on the JVM. */
object CaptureSnapshot {

    private const val VERSION = 1

    fun encode(captures: List<Capture>): String = JSONObject()
        .put("version", VERSION)
        .put("captures", JSONArray().also { array ->
            captures.forEach { capture ->
                array.put(
                    JSONObject()
                        .put("id", capture.id)
                        .put("kind", capture.kind.name)
                        .put("title", capture.title)
                        .put("capturedAt", capture.capturedAt)
                        // org.json drops a key whose value is null, which decode reads back as null.
                        .put("durationSeconds", capture.durationSeconds)
                        .put("place", capture.place)
                        .put("status", capture.status.name),
                )
            }
        })
        .toString()

    /**
     * Throws when [data] is not a snapshot this build can read. Repeated ids are refused, since the
     * review list uses the id as its key.
     */
    fun decode(data: String): List<Capture> {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val array = json.getJSONArray("captures")
        val captures = List(array.length()) { index ->
            val o = array.getJSONObject(index)
            Capture(
                id = o.getString("id"),
                kind = CaptureKind.valueOf(o.getString("kind")),
                title = o.getString("title"),
                capturedAt = o.getString("capturedAt"),
                durationSeconds = o.optionalInt("durationSeconds")?.also { require(it >= 0) { "negative duration" } },
                place = o.optionalString("place"),
                status = ReviewStatus.valueOf(o.getString("status")),
            )
        }
        require(captures.map { it.id }.toSet().size == captures.size) { "repeated capture id" }
        return captures
    }
}
