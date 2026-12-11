package com.infinitum.spectre

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the leads. Pure JSON, so it is testable on the JVM. */
object SpectreSnapshot {

    private const val VERSION = 1

    fun encode(leads: List<Lead>): String = JSONObject()
        .put("version", VERSION)
        .put("leads", JSONArray().also { array ->
            leads.forEach { lead ->
                array.put(
                    JSONObject()
                        .put("id", lead.id)
                        .put("name", lead.name)
                        .put("company", lead.company)
                        .put("email", lead.email)
                        .put("stage", lead.stage.name)
                        .put("valueCents", lead.valueCents)
                        .put("note", lead.note),
                )
            }
        })
        .toString()

    /**
     * Throws when [data] is not a snapshot this build can read. Repeated ids are refused, since the
     * lead list uses the id as its key.
     */
    fun decode(data: String): List<Lead> {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        val array = json.getJSONArray("leads")
        val leads = List(array.length()) { index ->
            val o = array.getJSONObject(index)
            Lead(
                id = o.getString("id"),
                name = o.getString("name"),
                company = o.getString("company"),
                email = o.getString("email"),
                stage = Stage.valueOf(o.getString("stage")),
                valueCents = o.getLong("valueCents"),
                note = o.getString("note"),
            )
        }
        require(leads.map { it.id }.toSet().size == leads.size) { "repeated lead id" }
        require(leads.all { it.valueCents in 0..SpectreRules.MAX_VALUE_CENTS }) { "lead value out of range" }
        return leads
    }
}
