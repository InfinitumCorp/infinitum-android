package com.infinitum.fabric

import org.json.JSONArray
import org.json.JSONObject

/** Saved form of the conversations. */
object FabricSnapshot {

    private const val VERSION = 1

    fun encode(conversations: List<Conversation>): String = JSONObject()
        .put("version", VERSION)
        .put("conversations", array(conversations) { c ->
            JSONObject()
                .put("id", c.id)
                .put("title", c.title)
                .put("unread", c.unread)
                .put("messages", array(c.messages) { m ->
                    JSONObject().put("id", m.id).put("fromMe", m.fromMe).put("text", m.text).put("sentAt", m.sentAtMillis)
                })
        })
        .toString()

    /** Throws when [data] is not a snapshot this build can read. */
    fun decode(data: String): List<Conversation> {
        val json = JSONObject(data)
        require(json.getInt("version") == VERSION) { "unknown snapshot version" }
        return json.getJSONArray("conversations").objects { c ->
            Conversation(
                id = c.getString("id"),
                title = c.getString("title"),
                unread = c.getInt("unread"),
                messages = c.getJSONArray("messages").objects { m ->
                    ChatMessage(m.getLong("id"), m.getBoolean("fromMe"), m.getString("text"), m.getLong("sentAt"))
                },
            )
        }
    }

    private fun <T> array(values: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { a -> values.forEach { a.put(encode(it)) } }

    private fun <T> JSONArray.objects(decode: (JSONObject) -> T): List<T> =
        List(length()) { decode(getJSONObject(it)) }
}
