package com.infinitum.gnosis

import org.json.JSONObject

/**
 * Saved form of the progress on findings: only each finding's status, since the findings themselves
 * come with the build. Pure JSON, so it is testable on the JVM.
 */
object FindingSnapshot {

    private const val VERSION = 1

    fun encode(findings: List<Finding>): String = JSONObject()
        .put("version", VERSION)
        .put("statuses", JSONObject().also { statuses ->
            findings.forEach { statuses.put(it.id, it.status.name) }
        })
        .toString()

    /** Status by finding id. Throws when [data] is not a snapshot this build can read. */
    fun decode(data: String): Map<String, FindingStatus> {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val statuses = json.getJSONObject("statuses")
        return statuses.keys().asSequence().associateWith { FindingStatus.valueOf(statuses.getString(it)) }
    }
}
