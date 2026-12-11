package com.infinitum.scalvs

import com.infinitum.core.persist.optionalString
import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the workforce, so a decision made once is not asked for again after a restart. */
object FleetSnapshot {

    private const val VERSION = 1

    fun encode(fleet: AgentFleet): String = JSONObject()
        .put("version", VERSION)
        .put("agents", array(fleet.agents.value) { a ->
            JSONObject().put("id", a.id).put("name", a.name).put("goal", a.goal).put("status", a.status.name)
        })
        .put("approvals", array(fleet.approvals.value) { r ->
            JSONObject().put("id", r.id).put("agentId", r.agentId).put("action", r.action).put("detail", r.detail)
        })
        .put("activity", array(fleet.activity.value) { e ->
            // put() drops a null value, which reads back as a workforce-wide event.
            JSONObject().put("at", e.timestampMillis).put("agentId", e.agentId).put("message", e.message)
        })
        .put("pausedBeforeApproval", JSONArray().also { a -> fleet.pausedWhileWaiting().forEach { a.put(it) } })
        .toString()

    /** Throws, leaving the fleet untouched, when [data] is not a snapshot this build can read. */
    fun restore(data: String, fleet: AgentFleet) {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val agents = json.getJSONArray("agents").objects { o ->
            Agent(o.getString("id"), o.getString("name"), o.getString("goal"), AgentStatus.valueOf(o.getString("status")))
        }
        val approvals = json.getJSONArray("approvals").objects { o ->
            ApprovalRequest(o.getString("id"), o.getString("agentId"), o.getString("action"), o.getString("detail"))
        }
        val activity = json.getJSONArray("activity").objects { o ->
            ActivityEntry(
                timestampMillis = o.getLong("at"),
                agentId = o.optionalString("agentId"),
                message = o.getString("message"),
            )
        }
        val pausedJson = json.getJSONArray("pausedBeforeApproval")
        val paused = List(pausedJson.length()) { pausedJson.getString(it) }.toSet()
        // The screens use these ids as list keys.
        require(agents.map { it.id }.toSet().size == agents.size) { "repeated agent id" }
        require(approvals.map { it.id }.toSet().size == approvals.size) { "repeated approval id" }
        // The fleet's approval gate must hold after a restore: a pending request belongs to a known
        // agent that is waiting, so a damaged snapshot cannot leave an agent running past a request
        // nobody decided, or stuck waiting on a request that does not exist.
        val waiting = agents.filter { it.status == AgentStatus.NEEDS_APPROVAL }.map { it.id }.toSet()
        require(approvals.map { it.agentId }.toSet() == waiting) { "approvals do not match waiting agents" }
        require(waiting.containsAll(paused)) { "paused marker for an agent that is not waiting" }
        fleet.restore(agents, approvals, activity, paused)
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
